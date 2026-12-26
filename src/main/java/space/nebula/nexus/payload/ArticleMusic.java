package space.nebula.nexus.payload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.io.Serializable;
import java.util.List;
import space.nebula.nexus.entity.FileMetadata;

/**
 * Ordered snapshots keep article soundtracks independent of future library
 * edits.
 */
public record ArticleMusic(boolean autoplay,
		@NotEmpty @Size(max = 50) List<@NotNull @Valid Track> tracks) implements Serializable {
	public record Track(@NotNull @Positive Long fileId, @Size(max = 200) String title, @Size(max = 200) String artist,
			@NotBlank @Size(max = 500) String src, String cover, String album, Double duration, List<Double> peaks,
			String lyricsKey) implements Serializable {
		public static Track from(FileMetadata file) {
			var info = file.getMusicDetails();
			var cover = file.getMusicCover();
			String name = file.getOriginalName().replaceFirst("\\.[^.]+$", "");
			if (name.isBlank())
				name = file.getOriginalName();
			return new Track(file.getId(),
					info == null ? name.substring(0, Math.min(name.length(), 200)) : info.title(),
					info == null || info.artist() == null ? "" : info.artist(), file.getFileUrl(),
					cover == null ? null : cover.getFileUrl(), info == null ? null : info.album(),
					info == null ? null : info.duration(), info == null ? null : info.peaks(),
					info != null && info.lyrics() != null && !info.lyrics().isBlank() ? file.getFileName() : null);
		}
	}
}
