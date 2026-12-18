package space.nebula.nexus.common.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import space.nebula.nexus.config.StorageProperties;
import space.nebula.nexus.common.exception.BusinessException;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalStorageProviderTest {

	@TempDir
	Path storageDirectory;

	@Test
	void exists_DistinguishesStoredAndMissingObjects() throws IOException {
		StorageProperties properties = new StorageProperties();
		properties.getLocal().setLocation(storageDirectory.toString());
		LocalStorageProvider provider = new LocalStorageProvider(properties);
		Files.writeString(storageDirectory.resolve("present.txt"), "present");

		assertTrue(provider.exists("present.txt"));
		assertFalse(provider.exists("missing.txt"));
	}

	@Test
	void storeAndExists_WithNestedDirectory_Success() throws IOException {
		StorageProperties properties = new StorageProperties();
		properties.getLocal().setLocation(storageDirectory.toString());
		LocalStorageProvider provider = new LocalStorageProvider(properties);

		String nestedFilename = "static/posts/nested-present.html";
		java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream("nested content".getBytes());
		provider.store(bais, nestedFilename);

		assertTrue(provider.exists(nestedFilename));
		assertTrue(Files.exists(storageDirectory.resolve("static/posts/nested-present.html")));
	}

	@Test
	void open_ReturnsStoredBytes() throws IOException {
		StorageProperties properties = new StorageProperties();
		properties.getLocal().setLocation(storageDirectory.toString());
		LocalStorageProvider provider = new LocalStorageProvider(properties);
		Files.writeString(storageDirectory.resolve("note.txt"), "field note");

		try (var in = provider.open("note.txt")) {
			assertEquals("field note", new String(in.readAllBytes()));
		}
	}

	@Test
	void rejectsRootAbsoluteAndParentPaths() {
		var properties = new StorageProperties();
		properties.getLocal().setLocation(storageDirectory.toString());
		var provider = new LocalStorageProvider(properties);
		for (var name : java.util.List.of("", ".", "static/..", "../other", "dir\\file",
				storageDirectory.resolve("audio.mp3").toString())) {
			assertThrows(BusinessException.class, () -> provider.store(java.io.InputStream.nullInputStream(), name));
			assertThrows(BusinessException.class, () -> provider.delete(name));
			assertThrows(BusinessException.class, () -> provider.open(name));
			assertThrows(BusinessException.class, () -> provider.exists(name));
		}
	}

	@Test
	void rejectsLinkedParentsAndObjects(@TempDir Path outside) throws IOException {
		var properties = new StorageProperties();
		properties.getLocal().setLocation(storageDirectory.toString());
		var provider = new LocalStorageProvider(properties);
		var original = Files.writeString(outside.resolve("audio.mp3"), "original");
		Files.createSymbolicLink(storageDirectory.resolve("alias"), outside);
		Files.createSymbolicLink(storageDirectory.resolve("track.mp3"), original);
		for (var name : java.util.List.of("alias/audio.mp3", "track.mp3")) {
			assertThrows(BusinessException.class, () -> provider.store(java.io.InputStream.nullInputStream(), name));
			assertThrows(BusinessException.class, () -> provider.delete(name));
			assertThrows(BusinessException.class, () -> provider.open(name));
			assertThrows(BusinessException.class, () -> provider.exists(name));
		}
		assertEquals("original", Files.readString(original));
	}
}
