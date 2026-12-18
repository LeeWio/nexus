package space.nebula.nexus.service.impl;

import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.common.annotation.LogOperation;
import space.nebula.nexus.common.constant.BusinessCode;
import space.nebula.nexus.common.exception.BusinessException;
import space.nebula.nexus.common.exception.ResourceNotFoundException;
import space.nebula.nexus.common.storage.StorageProvider;
import space.nebula.nexus.entity.FileMetadata;
import space.nebula.nexus.entity.User;
import space.nebula.nexus.mapper.FileMapper;
import space.nebula.nexus.payload.response.AssetUsageResponse;
import space.nebula.nexus.payload.response.FileResponse;
import space.nebula.nexus.payload.response.PageResult;
import space.nebula.nexus.payload.response.StorageIntegrityResponse;
import space.nebula.nexus.payload.response.StorageInventoryResponse;
import space.nebula.nexus.repository.FileRepository;
import space.nebula.nexus.repository.UserRepository;
import space.nebula.nexus.security.util.SecurityUtil;
import space.nebula.nexus.service.AssetUsageService;
import space.nebula.nexus.service.IFileService;
import space.nebula.nexus.utils.FileUtil;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;

/**
 * Professional implementation of File Management Service. Enhanced with deep
 * MIME detection, security validation, automated image processing, and
 * content-based deduplication using SHA-256.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl implements IFileService {

	private static final int MAX_INTEGRITY_PAGE_SIZE = 200;

	private final StorageProvider storageProvider;
	private final FileRepository fileRepository;
	private final AssetUsageService assetUsageService;
	private final UserRepository userRepository;
	private final FileMapper fileMapper;
	private final FileUtil fileUtil;
	private final space.nebula.nexus.config.StorageProperties storageProperties;

	@Autowired
	@Lazy
	private IFileService self;

	@Override
	public ApiResponse<FileResponse> uploadFile(MultipartFile file, boolean musicImport) {
		Assert.isFalse(file.isEmpty(),
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "Cannot process empty file payload"));

		if (file.getSize() > storageProperties.getMaxFileSize()) {
			throw new BusinessException(BusinessCode.FILE_SIZE_LIMIT, formatFileSize(file.getSize()),
					formatFileSize(storageProperties.getMaxFileSize()));
		}

		String fileHash;
		try (var is = file.getInputStream()) {
			fileHash = SecureUtil.sha256(is);
		} catch (IOException e) {
			log.error("Fatal I/O error during hash generation", e);
			throw new BusinessException(BusinessCode.ERROR, "System failed to process the file");
		}

		// JVM-local locking to serialize concurrent uploads of the same file content.
		// Since lock is acquired outside transaction, transaction is guaranteed to
		// commit before next thread enters.
		synchronized (fileHash.intern()) {
			return self.doUploadFile(file, fileHash, musicImport);
		}
	}

	@Override
	@Transactional
	@LogOperation(value = "Upload File", logArgs = false)
	public ApiResponse<FileResponse> doUploadFile(MultipartFile file, String fileHash, boolean musicImport) {
		List<String> newlyStoredFiles = new ArrayList<>();
		try {
			// 1. Content-based Deduplication (SHA-256) - Streaming approach
			var existingFile = fileRepository.findFirstByFileHash(fileHash);
			if (existingFile.isPresent()) {
				FileMetadata metadata = existingFile.get();
				// Import retries reuse the same audio or artwork. Actual uses are tracked by
				// AssetUsageService.
				if (!musicImport || !isMusicAsset(metadata)) {
					metadata.setReferenceCount(metadata.getReferenceCount() + 1);
					fileRepository.save(metadata);
				}
				log.info("File deduplicated: existing asset reused (ID: {})", metadata.getId());
				return ApiResponse.success("File reused via deduplication", fileMapper.toResponse(metadata));
			}

			var originalFilename = StringUtils.cleanPath(Objects.requireNonNull(file.getOriginalFilename()));
			var extension = extractFileExtension(originalFilename);

			// 2. Deep MIME detection for security - Streaming approach
			String detectedMimeType;
			try (var is = file.getInputStream()) {
				detectedMimeType = fileUtil.detectMimeType(is);
			}
			log.debug("Deep MIME verification: detected {} for file {}", detectedMimeType, originalFilename);

			// SVG XML-XSS script injection defense
			if ("image/svg+xml".equals(detectedMimeType) || ".svg".equalsIgnoreCase(extension)) {
				checkSvgScriptSecurity(file.getBytes());
			}

			if (!storageProperties.getAllowedMimeTypes().contains(detectedMimeType)) {
				log.warn("Security rejection: Unsupported MIME type {}", detectedMimeType);
				throw new BusinessException(BusinessCode.FILE_TYPE_NOT_SUPPORTED, detectedMimeType,
						String.join(", ", storageProperties.getAllowedMimeTypes()));
			}

			var uniqueName = IdUtil.fastSimpleUUID() + extension;
			String thumbnailUrl = null;
			Integer width = null, height = null;
			long finalSize = file.getSize();

			// 3. specialized processing for images
			if (fileUtil.isImage(detectedMimeType)) {
				byte[] fileBytes = file.getBytes();

				// Strip private EXIF metadata from JPEG and PNG images
				if ("image/jpeg".equals(detectedMimeType)) {
					fileBytes = stripImageMetadata(fileBytes, "jpeg");
				} else if ("image/png".equals(detectedMimeType)) {
					fileBytes = stripImageMetadata(fileBytes, "png");
				}

				var dimensions = fileUtil.getImageDimensions(fileBytes);
				if (dimensions != null) {
					width = dimensions.width();
					height = dimensions.height();
				}

				if (fileUtil.supportsThumbnailGeneration(detectedMimeType)) {
					try {
						var thumbnailBytes = fileUtil.generateThumbnail(fileBytes, 300, 300);
						var thumbnailName = "thumb_" + fileStem(uniqueName) + ".jpg";
						storageProvider.store(new ByteArrayInputStream(thumbnailBytes), thumbnailName);
						newlyStoredFiles.add(thumbnailName);
						thumbnailUrl = storageProvider.getUrl(thumbnailName);
						log.info("Generated JPEG thumbnail: {}", thumbnailName);
					} catch (IOException | RuntimeException e) {
						log.warn("Non-critical failure in thumbnail generation: {}", e.getMessage());
					}
				}

				// Final storage with potentially converted bytes
				storageProvider.store(new ByteArrayInputStream(fileBytes), uniqueName);
				newlyStoredFiles.add(uniqueName);
				finalSize = (long) fileBytes.length;
			} else {
				// 4. Non-image Asset Persistence
				try (var is = file.getInputStream()) {
					storageProvider.store(is, uniqueName);
					newlyStoredFiles.add(uniqueName);
				}
				finalSize = file.getSize();
			}

			User uploader = null;
			try {
				uploader = SecurityUtil.getCurrentUserOrThrow(userRepository);
			} catch (Exception e) {
				log.debug("File uploaded by anonymous/system process");
			}

			var metadata = new FileMetadata();
			metadata.setFileName(uniqueName);
			metadata.setOriginalName(originalFilename);
			metadata.setFileUrl(storageProvider.getUrl(uniqueName));
			metadata.setFileSize(finalSize);
			metadata.setFileType(detectedMimeType);
			metadata.setThumbnailUrl(thumbnailUrl);
			metadata.setWidth(width);
			metadata.setHeight(height);
			metadata.setUploader(uploader);
			metadata.setFileHash(fileHash);
			metadata.setReferenceCount(1);

			var savedFile = fileRepository.save(metadata);
			fileRepository.flush();
			newlyStoredFiles.clear();
			log.info("File asset indexed successfully: {} (ID: {})", uniqueName, savedFile.getId());

			return ApiResponse.success("File uploaded successfully", fileMapper.toResponse(savedFile));

		} catch (IOException e) {
			cleanupNewlyStoredFiles(newlyStoredFiles);
			log.error("Fatal I/O error during file processing: {}", file.getOriginalFilename(), e);
			throw new BusinessException(BusinessCode.ERROR, "System failed to process the file");
		} catch (RuntimeException e) {
			cleanupNewlyStoredFiles(newlyStoredFiles);
			throw e;
		}
	}

	@Override
	@Transactional(readOnly = true)
	public ApiResponse<PageResult<FileResponse>> searchFiles(String keyword, Pageable pageable) {
		var sort = pageable.getSortOr(Sort.by(Sort.Direction.DESC, "createdAt"));
		if (sort.getOrderFor("id") == null) {
			sort = sort.and(Sort.by(Sort.Direction.DESC, "id"));
		}
		var ordered = pageable.isPaged()
				? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort)
				: Pageable.unpaged(sort);
		String term = StrUtil.trim(keyword);
		Page<FileMetadata> page = StrUtil.isBlank(term)
				? fileRepository.findByIsDeletedFalse(ordered)
				: fileRepository
						.findByIsDeletedFalseAndOriginalNameContainingIgnoreCaseOrIsDeletedFalseAndFileNameContainingIgnoreCase(
								term, term, ordered);
		return ApiResponse.success(PageResult.of(page.map(fileMapper::toResponse)));
	}

	@Override
	@Transactional(readOnly = true)
	public ApiResponse<StorageInventoryResponse> getStorageInventory() {
		var inventory = fileRepository.summarizeStorageInventory();

		return ApiResponse.success(new StorageInventoryResponse(getConfiguredStorageProviderType(),
				numberOrZero(inventory.getAssetCount()), numberOrZero(inventory.getLogicalBytes()),
				numberOrZero(inventory.getTotalReferences()), inventory.getOldestAssetAt(),
				inventory.getNewestAssetAt()));
	}

	@Override
	@Transactional(readOnly = true)
	public ApiResponse<StorageIntegrityResponse> verifyStorageIntegrity(Pageable pageable) {
		var verifiedPageable = PageRequest.of(pageable.getPageNumber(),
				Math.min(pageable.getPageSize(), MAX_INTEGRITY_PAGE_SIZE), Sort.by("id").ascending());
		var assets = fileRepository.findByIsDeletedFalse(verifiedPageable);
		List<StorageIntegrityResponse.MissingObject> missingObjects = new ArrayList<>();

		for (FileMetadata asset : assets.getContent()) {
			if (!storageProvider.exists(asset.getFileName())) {
				missingObjects.add(new StorageIntegrityResponse.MissingObject(asset.getId(), "original"));
			}

			String thumbnailName = AssetUsageService.thumbnailObjectName(asset);
			if (thumbnailName != null && !storageProvider.exists(thumbnailName)) {
				missingObjects.add(new StorageIntegrityResponse.MissingObject(asset.getId(), "thumbnail"));
			}
		}

		return ApiResponse.success(new StorageIntegrityResponse(getConfiguredStorageProviderType(),
				assets.getNumberOfElements(), missingObjects.size(), assets.getTotalElements(), assets.getNumber() + 1,
				assets.getSize(), assets.getTotalPages(), List.copyOf(missingObjects)));
	}

	private long numberOrZero(Long value) {
		return value == null ? 0L : value;
	}

	private String getConfiguredStorageProviderType() {
		return StringUtils.hasText(storageProperties.getType()) ? storageProperties.getType() : "local";
	}

	@Override
	@Transactional(readOnly = true)
	public ApiResponse<AssetUsageResponse> getFileUsage(String fileName) {
		return ApiResponse.success(assetUsageService.getUsage(findActiveAsset(fileName)));
	}

	private static boolean isMusicAsset(FileMetadata file) {
		String type = file.getFileType();
		return type != null
				&& (type.startsWith("audio/") || List.of("image/jpeg", "image/png", "image/webp").contains(type));
	}

	private FileMetadata findActiveAsset(String fileName) {
		var sanitizedName = StringUtils.cleanPath(fileName);
		Assert.isFalse(sanitizedName.contains(".."),
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "Invalid file path"));
		return fileRepository.findByFileName(sanitizedName).filter(file -> !Boolean.TRUE.equals(file.getIsDeleted()))
				.orElseThrow(() -> new ResourceNotFoundException("File", "name", sanitizedName));
	}

	@Override
	@Transactional
	@LogOperation("Delete File")
	public ApiResponse<Void> deleteFile(String fileName) {
		var metadata = findActiveAsset(fileName);
		String sanitizedName = metadata.getFileName();
		Assert.isFalse(assetUsageService.isInUse(metadata),
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "File is in use and cannot be deleted"));

		// Older imports counted retries as references. For initialized tracks the usage
		// check above
		// already accounts for article bodies, soundtracks, revisions, drafts and
		// homepage selections.
		metadata.setReferenceCount(metadata.getMusicDetails() == null ? metadata.getReferenceCount() - 1 : 0);

		if (metadata.getReferenceCount() > 0) {
			fileRepository.save(metadata);
			log.info("File reference decremented for: {}. Current count: {}", sanitizedName,
					metadata.getReferenceCount());
			return ApiResponse.success("File reference removed", null);
		}

		// 2. Delete metadata transactionally, then purge physical objects only after
		// commit so a database rollback never leaves a live row pointing to a missing
		// file.
		List<String> filesToDelete = new ArrayList<>();
		filesToDelete.add(sanitizedName);
		String thumbnailName = AssetUsageService.thumbnailObjectName(metadata);
		if (thumbnailName != null) {
			filesToDelete.add(thumbnailName);
		}

		fileRepository.delete(metadata);
		registerStorageDeletionAfterCommit(filesToDelete);
		log.info("File asset and related records purged for: {}", sanitizedName);

		return ApiResponse.success("File permanently deleted", null);
	}

	private void cleanupNewlyStoredFiles(List<String> fileNames) {
		for (String fileName : fileNames) {
			try {
				storageProvider.delete(fileName);
			} catch (RuntimeException cleanupError) {
				log.error("Failed to clean up newly stored file {} after upload failure", fileName, cleanupError);
			}
		}
	}

	private void registerStorageDeletionAfterCommit(List<String> fileNames) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			// Supports direct service invocation in maintenance tools while normal web
			// requests still use the transaction-aware path below.
			cleanupNewlyStoredFiles(fileNames);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				for (String fileName : fileNames) {
					try {
						storageProvider.delete(fileName);
					} catch (RuntimeException e) {
						log.error("Failed to delete committed storage object {}", fileName, e);
					}
				}
			}
		});
	}

	private String extractFileExtension(String filename) {
		int dotIndex = filename.lastIndexOf('.');
		if (dotIndex <= 0)
			return "";
		String extension = filename.substring(dotIndex);
		if (!extension.matches("[.][A-Za-z0-9]{1,16}"))
			throw new BusinessException(BusinessCode.BAD_REQUEST, "Invalid file extension");
		return extension;
	}

	private String fileStem(String filename) {
		int dotIndex = filename.lastIndexOf('.');
		return dotIndex > 0 ? filename.substring(0, dotIndex) : filename;
	}

	private String formatFileSize(long size) {
		if (size <= 0)
			return "0 B";
		final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
		int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
		return new java.text.DecimalFormat("#,##0.#").format(size / Math.pow(1024, digitGroups)) + " "
				+ units[digitGroups];
	}

	private void checkSvgScriptSecurity(byte[] fileBytes) {
		try {
			String content = new String(fileBytes, java.nio.charset.StandardCharsets.UTF_8);
			String lowerContent = content.toLowerCase();

			// Scan for malicious tags, javascript schemes, or XML External Entity (XXE)
			// vectors
			if (lowerContent.contains("<script") || lowerContent.contains("javascript:")
					|| lowerContent.contains("onload=") || lowerContent.contains("onerror=")
					|| lowerContent.contains("<!entity") || lowerContent.contains("<!doctype")) {
				log.warn("Security violation: Malicious scripts or XML entities detected in uploaded SVG file.");
				throw new BusinessException(BusinessCode.BAD_REQUEST,
						"SVG file is rejected due to security risk (potential XSS/XXE scripts detected).");
			}
		} catch (BusinessException ex) {
			throw ex;
		} catch (Exception e) {
			log.warn("Failed to parse SVG file for security scan: {}", e.getMessage());
		}
	}

	private byte[] stripImageMetadata(byte[] fileBytes, String format) {
		try (java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(fileBytes);
				java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
			java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(bais);
			if (image != null) {
				// Reading and writing via ImageIO naturally drops all EXIF/app segments!
				boolean success = javax.imageio.ImageIO.write(image, format, baos);
				if (success) {
					log.info("Successfully stripped EXIF/metadata from uploaded {} image.", format);
					return baos.toByteArray();
				}
			}
		} catch (Exception e) {
			log.warn("Failed to strip image metadata, falling back to original: {}", e.getMessage());
		}
		return fileBytes;
	}
}
