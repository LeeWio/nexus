package space.nebula.nexus.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockMultipartFile;
import space.nebula.nexus.common.storage.StorageProvider;
import space.nebula.nexus.config.StorageProperties;
import space.nebula.nexus.entity.FileMetadata;
import space.nebula.nexus.mapper.FileMapper;
import space.nebula.nexus.payload.response.StorageIntegrityResponse;
import space.nebula.nexus.repository.FileRepository;
import space.nebula.nexus.repository.UserRepository;
import space.nebula.nexus.utils.FileUtil;
import space.nebula.nexus.service.AssetUsageService;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FileServiceImplTest {

	@Mock
	private StorageProvider storageProvider;
	@Mock
	private FileRepository fileRepository;

	@Mock
	private AssetUsageService assetUsageService;
	@Mock
	private UserRepository userRepository;
	@Mock
	private FileMapper fileMapper;
	@Mock
	private FileUtil fileUtil;
	@Mock
	private StorageProperties storageProperties;

	@InjectMocks
	private FileServiceImpl fileService;

	@BeforeEach
	void setUp() throws java.io.IOException {
		lenient().when(storageProperties.getMaxFileSize()).thenReturn(10485760L);
		lenient().when(storageProperties.getAllowedMimeTypes()).thenReturn(Arrays.asList("image/jpeg", "image/png"));
		org.springframework.test.util.ReflectionTestUtils.setField(fileService, "self", fileService);
	}

	@Test
	void searchFilesUsesLatestFirstAndStableTieBreaker() {
		var ordering = Sort.by(Sort.Direction.DESC, "createdAt", "id");
		var request = PageRequest.of(1, 20, ordering);
		when(fileRepository.findByIsDeletedFalse(request)).thenReturn(Page.empty(request));

		var result = fileService.searchFiles(" ", PageRequest.of(1, 20)).data();

		assertEquals(2, result.getPage());
		verify(fileRepository).findByIsDeletedFalse(request);
	}

	@Test
	void uploadFile_Deduplication_Success() throws IOException {
		MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", "test content".getBytes());
		FileMetadata existingMetadata = new FileMetadata();
		existingMetadata.setId(1L);
		existingMetadata.setReferenceCount(1);

		when(fileRepository.findFirstByFileHash(anyString())).thenReturn(Optional.of(existingMetadata));
		when(fileMapper.toResponse(any())).thenReturn(null);

		var response = fileService.uploadFile(file);

		assertEquals(200, response.code());
		assertEquals(2, existingMetadata.getReferenceCount());
		verify(fileRepository).save(existingMetadata);
		verify(storageProvider, never()).store(any(), any());
	}

	@Test
	void uploadFile_NewFile_Success() throws IOException {
		MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", "test content".getBytes());

		when(fileRepository.findFirstByFileHash(anyString())).thenReturn(Optional.empty());
		when(fileUtil.detectMimeType(any(InputStream.class))).thenReturn("image/jpeg");
		when(fileUtil.isImage("image/jpeg")).thenReturn(true);
		when(fileUtil.getImageDimensions(any())).thenReturn(new FileUtil.ImageDimensions(100, 100));
		when(fileUtil.supportsThumbnailGeneration("image/jpeg")).thenReturn(true);
		when(fileUtil.generateThumbnail(any(), anyInt(), anyInt())).thenReturn("thumb content".getBytes());
		when(storageProvider.getUrl(anyString())).thenReturn("http://example.com/file.jpg");
		when(fileRepository.save(any(FileMetadata.class))).thenAnswer(i -> {
			FileMetadata fm = i.getArgument(0);
			fm.setId(100L);
			return fm;
		});

		var response = fileService.uploadFile(file);

		assertEquals(200, response.code());
		verify(storageProvider, times(2)).store(any(), any()); // one for image, one for thumbnail
		verify(fileRepository).save(any(FileMetadata.class));
		verify(fileRepository).flush();
	}

	@Test
	void uploadFile_AudioFile_Success() throws IOException {
		MockMultipartFile file = new MockMultipartFile("file", "recording.m4a", "audio/mp4",
				"audio content".getBytes());

		when(fileRepository.findFirstByFileHash(anyString())).thenReturn(Optional.empty());
		when(storageProperties.getAllowedMimeTypes()).thenReturn(Arrays.asList("audio/mp4"));
		when(fileUtil.detectMimeType(any(InputStream.class))).thenReturn("audio/mp4");
		when(fileUtil.isImage("audio/mp4")).thenReturn(false);
		when(storageProvider.getUrl(anyString())).thenReturn("http://example.com/recording.m4a");
		when(fileRepository.save(any(FileMetadata.class))).thenAnswer(i -> {
			FileMetadata metadata = i.getArgument(0);
			metadata.setId(101L);
			return metadata;
		});

		var response = fileService.uploadFile(file);

		assertEquals(200, response.code());
		verify(storageProvider).store(any(), endsWith(".m4a"));
		verify(fileRepository).save(argThat(metadata -> "audio/mp4".equals(metadata.getFileType())));
	}

	@Test
	void uploadFile_DatabaseFailure_CleansUpStoredObjects() throws IOException {
		MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", "test content".getBytes());
		when(fileRepository.findFirstByFileHash(anyString())).thenReturn(Optional.empty());
		when(fileUtil.detectMimeType(any(InputStream.class))).thenReturn("image/jpeg");
		when(fileUtil.isImage("image/jpeg")).thenReturn(true);
		when(fileUtil.supportsThumbnailGeneration("image/jpeg")).thenReturn(true);
		when(fileUtil.generateThumbnail(any(), anyInt(), anyInt())).thenReturn("thumb content".getBytes());
		when(storageProvider.getUrl(anyString())).thenReturn("http://example.com/file.jpg");
		when(fileRepository.save(any(FileMetadata.class))).thenAnswer(invocation -> invocation.getArgument(0));
		doThrow(new RuntimeException("database unavailable")).when(fileRepository).flush();

		assertThrows(RuntimeException.class, () -> fileService.uploadFile(file));

		verify(storageProvider, times(2)).delete(anyString());
	}

	@Test
	void deleteFile_Permanent_Success() {
		String fileName = "test.jpg";
		FileMetadata metadata = new FileMetadata();
		metadata.setFileName(fileName);
		metadata.setReferenceCount(1);

		when(fileRepository.findByFileName(fileName)).thenReturn(Optional.of(metadata));

		var response = fileService.deleteFile(fileName);

		assertEquals(200, response.code());
		verify(storageProvider).delete(fileName);
		verify(fileRepository).delete(metadata);
	}

	@Test
	void deleteFile_RejectsReferencedAssetsBeforeChangingReferenceCount() {
		String fileName = "moment.jpg";
		FileMetadata metadata = new FileMetadata();
		metadata.setId(7L);
		metadata.setFileName(fileName);
		metadata.setReferenceCount(1);
		when(fileRepository.findByFileName(fileName)).thenReturn(Optional.of(metadata));
		when(assetUsageService.isInUse(metadata)).thenReturn(true);

		var exception = assertThrows(space.nebula.nexus.common.exception.BusinessException.class,
				() -> fileService.deleteFile(fileName));

		assertEquals("File is in use and cannot be deleted", exception.getMessage());
		assertEquals(1, metadata.getReferenceCount());
		verify(fileRepository, never()).delete(any(FileMetadata.class));
		verify(storageProvider, never()).delete(anyString());
	}

	@Test
	void uploadFile_SizeExceeded_ThrowsException() {
		MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", new byte[10485761]);

		var ex = assertThrows(space.nebula.nexus.common.exception.BusinessException.class,
				() -> fileService.uploadFile(file));
		assertEquals(41301, ex.getCode());
		assertArrayEquals(new Object[]{"10 MB", "10 MB"}, ex.getArgs());
	}

	@Test
	void uploadFile_MimeNotAllowed_ThrowsException() throws IOException {
		MockMultipartFile file = new MockMultipartFile("file", "test.txt", "text/plain", "content".getBytes());

		when(fileRepository.findFirstByFileHash(anyString())).thenReturn(Optional.empty());
		when(fileUtil.detectMimeType(any(InputStream.class))).thenReturn("text/plain");

		var ex = assertThrows(space.nebula.nexus.common.exception.BusinessException.class,
				() -> fileService.uploadFile(file));
		assertEquals(40003, ex.getCode());
		assertArrayEquals(new Object[]{"text/plain", "image/jpeg, image/png"}, ex.getArgs());
	}

	@Test
	void uploadFile_SvgMalicious_ThrowsException() {
		String svgContent = "<?xml version=\"1.0\" standalone=\"no\"?><svg><script>alert('XSS')</script></svg>";
		MockMultipartFile file = new MockMultipartFile("file", "test.svg", "image/svg+xml", svgContent.getBytes());

		var ex = assertThrows(space.nebula.nexus.common.exception.BusinessException.class,
				() -> fileService.uploadFile(file));
		assertEquals(400, ex.getCode());
		assertEquals("SVG file is rejected due to security risk (potential XSS/XXE scripts detected).",
				ex.getMessage());
	}

	@Test
	void getStorageInventory_ReturnsAggregateMetadata() {
		FileRepository.StorageInventoryProjection inventory = mock(FileRepository.StorageInventoryProjection.class);
		java.time.LocalDateTime oldest = java.time.LocalDateTime.of(2026, 1, 1, 8, 0);
		java.time.LocalDateTime newest = java.time.LocalDateTime.of(2026, 8, 11, 8, 0);

		when(fileRepository.summarizeStorageInventory()).thenReturn(inventory);
		when(inventory.getAssetCount()).thenReturn(2L);
		when(inventory.getLogicalBytes()).thenReturn(1_024L);
		when(inventory.getTotalReferences()).thenReturn(3L);
		when(inventory.getOldestAssetAt()).thenReturn(oldest);
		when(inventory.getNewestAssetAt()).thenReturn(newest);
		when(storageProperties.getType()).thenReturn("local");

		var response = fileService.getStorageInventory();

		assertEquals(200, response.code());
		assertEquals("local", response.data().providerType());
		assertEquals(2L, response.data().assetCount());
		assertEquals(1_024L, response.data().logicalBytes());
		assertEquals(3L, response.data().totalReferences());
		assertEquals(oldest, response.data().oldestAssetAt());
		assertEquals(newest, response.data().newestAssetAt());
	}

	@Test
	void verifyStorageIntegrity_ReturnsMissingOriginalsAndThumbnails() {
		FileMetadata healthyAsset = new FileMetadata();
		healthyAsset.setId(1L);
		healthyAsset.setFileName("healthy.jpg");

		FileMetadata incompleteAsset = new FileMetadata();
		incompleteAsset.setId(2L);
		incompleteAsset.setFileName("missing.jpg");
		incompleteAsset.setThumbnailUrl("/api/v1/public/files/thumb_missing.webp");

		PageRequest pageable = PageRequest.of(0, 100);
		when(fileRepository.findByIsDeletedFalse(any()))
				.thenReturn(new PageImpl<>(java.util.List.of(healthyAsset, incompleteAsset), pageable, 2));
		when(storageProvider.exists("healthy.jpg")).thenReturn(true);
		when(storageProvider.exists("missing.jpg")).thenReturn(false);
		when(storageProvider.exists("thumb_missing.webp")).thenReturn(false);
		when(storageProperties.getType()).thenReturn("local");

		var response = fileService.verifyStorageIntegrity(pageable);

		assertEquals(200, response.code());
		assertEquals("local", response.data().providerType());
		assertEquals(2L, response.data().checkedAssetCount());
		assertEquals(2L, response.data().missingObjectCount());
		assertEquals(2L, response.data().totalActiveAssetCount());
		assertEquals(1, response.data().page());
		assertEquals(1, response.data().totalPages());
		assertEquals(java.util.List.of(new StorageIntegrityResponse.MissingObject(2L, "original"),
				new StorageIntegrityResponse.MissingObject(2L, "thumbnail")), response.data().missingObjects());
		verify(fileRepository).findByIsDeletedFalse(PageRequest.of(0, 100, Sort.by("id").ascending()));
	}

	@Test
	void musicRetriesReuseFilesAndOneDeleteRemovesAnUnusedLegacyTrack() throws IOException {
		var file = new MockMultipartFile("file", "song.mp3", "audio/mpeg", "audio".getBytes());
		var asset = new FileMetadata();
		asset.setFileName("song.mp3");
		asset.setFileType("audio/mpeg");
		asset.setMusicDetails(
				new space.nebula.nexus.payload.MusicDetails("Song", null, null, null, null, null, null, false));
		when(fileRepository.findFirstByFileHash(anyString())).thenReturn(Optional.of(asset));
		fileService.uploadFile(file, true);
		fileService.uploadFile(file, true);
		assertEquals(1, asset.getReferenceCount());
		verify(storageProvider, never()).store(any(), any());
		asset.setReferenceCount(3);
		when(fileRepository.findByFileName("song.mp3")).thenReturn(Optional.of(asset));
		when(assetUsageService.isInUse(asset)).thenReturn(true, false);
		assertThrows(space.nebula.nexus.common.exception.BusinessException.class,
				() -> fileService.deleteFile("song.mp3"));
		assertEquals(3, asset.getReferenceCount());
		fileService.deleteFile("song.mp3");
		verify(fileRepository).delete(asset);
		verify(storageProvider).delete("song.mp3");
	}

	@Test
	void rejectsPathSeparatorsInUploadExtension() {
		var upload = new MockMultipartFile("file", "track.mp3/subfile", "audio/mpeg", "audio".getBytes());
		var error = assertThrows(space.nebula.nexus.common.exception.BusinessException.class,
				() -> fileService.uploadFile(upload, true));
		assertEquals("Invalid file extension", error.getMessage());
		verifyNoInteractions(storageProvider);
	}
}
