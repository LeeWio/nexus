package space.nebula.nexus.common.storage;

import lombok.extern.slf4j.Slf4j;
import space.nebula.nexus.common.exception.BusinessException;
import space.nebula.nexus.config.StorageProperties;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * Enhanced implementation for local filesystem storage.
 */
@Slf4j
public class LocalStorageProvider implements StorageProvider {

	private final Path rootLocation;
	private final String baseUrl;

	public LocalStorageProvider(StorageProperties properties) {
		Path configuredRoot = Paths.get(properties.getLocal().getLocation()).toAbsolutePath().normalize();
		this.baseUrl = properties.getLocal().getBaseUrl();
		try {
			this.rootLocation = Files.createDirectories(configuredRoot).toRealPath();
		} catch (IOException e) {
			throw new BusinessException("Storage location could not be initialized: " + configuredRoot);
		}
	}

	@Override
	public String store(InputStream inputStream, String filename) {
		try {
			Path destinationFile = validateFilenameAndResolve(filename);

			// Create parent directories if they don't exist
			Files.createDirectories(destinationFile.getParent());

			Files.copy(inputStream, destinationFile, StandardCopyOption.REPLACE_EXISTING);
			return filename;
		} catch (IOException e) {
			log.error("Failed to store file {}", filename, e);
			throw new BusinessException("Failed to store file: " + filename);
		}
	}

	@Override
	public void delete(String filename) {
		try {
			Path file = validateFilenameAndResolve(filename);
			Files.deleteIfExists(file);
		} catch (IOException e) {
			log.error("Could not delete file {}", filename, e);
		}
	}

	@Override
	public boolean exists(String filename) {
		try {
			BasicFileAttributes attributes = Files.readAttributes(validateFilenameAndResolve(filename),
					BasicFileAttributes.class);
			return attributes.isRegularFile();
		} catch (NoSuchFileException e) {
			return false;
		} catch (IOException e) {
			log.error("Could not inspect local storage object {}", filename, e);
			throw new BusinessException("Could not inspect local storage object");
		}
	}

	private Path validateFilenameAndResolve(String filename) throws IOException {
		if (filename == null || filename.isBlank() || filename.contains("..") || filename.contains("\\")
				|| filename.indexOf(0) >= 0 || Path.of(filename).isAbsolute())
			throw new BusinessException("Invalid filename format");

		Path resolved = rootLocation.resolve(filename).normalize();
		if (!resolved.startsWith(rootLocation) || resolved.equals(rootLocation))
			throw new BusinessException("File path is outside the storage directory");

		// Nested static pages are valid, but no object or parent may be a symlink.
		for (Path part = resolved; !part.equals(rootLocation); part = part.getParent()) {
			if (Files.isSymbolicLink(part))
				throw new BusinessException("Storage paths cannot contain symbolic links");
		}
		return resolved;
	}

	@Override
	public String getUrl(String filename) {
		return baseUrl + filename;
	}

	@Override
	public InputStream open(String filename) {
		try {
			return Files.newInputStream(validateFilenameAndResolve(filename));
		} catch (NoSuchFileException e) {
			throw new BusinessException("Stored file not found: " + filename);
		} catch (IOException e) {
			log.error("Could not open local storage object {}", filename, e);
			throw new BusinessException("Could not open local storage object");
		}
	}
}
