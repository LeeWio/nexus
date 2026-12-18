package space.nebula.nexus.service;

import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.payload.response.AssetUsageResponse;
import space.nebula.nexus.payload.response.FileResponse;
import space.nebula.nexus.payload.response.PageResult;
import space.nebula.nexus.payload.response.StorageIntegrityResponse;
import space.nebula.nexus.payload.response.StorageInventoryResponse;

public interface IFileService {
	default ApiResponse<FileResponse> uploadFile(MultipartFile file) {
		return uploadFile(file, false);
	}

	ApiResponse<FileResponse> uploadFile(MultipartFile file, boolean musicImport);

	ApiResponse<FileResponse> doUploadFile(MultipartFile file, String fileHash, boolean musicImport);

	ApiResponse<AssetUsageResponse> getFileUsage(String fileName);

	ApiResponse<Void> deleteFile(String fileName);

	ApiResponse<PageResult<FileResponse>> searchFiles(String keyword, Pageable pageable);

	ApiResponse<StorageInventoryResponse> getStorageInventory();

	ApiResponse<StorageIntegrityResponse> verifyStorageIntegrity(Pageable pageable);
}
