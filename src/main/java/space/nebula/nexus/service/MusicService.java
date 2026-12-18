package space.nebula.nexus.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import space.nebula.nexus.common.exception.BusinessException;
import space.nebula.nexus.entity.FileMetadata;
import space.nebula.nexus.payload.ArticleMusic.Track;
import space.nebula.nexus.payload.MusicDetails;
import space.nebula.nexus.payload.response.PageResult;
import space.nebula.nexus.repository.FileRepository;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MusicService {
	private final FileRepository files;

	public record Entry(Track track, String fileName, Long coverId, String lyrics, Long version, boolean coverPending) {
		static Entry of(FileMetadata file) {
			return new Entry(Track.from(file), file.getFileName(),
					file.getMusicCover() == null ? null : file.getMusicCover().getId(),
					file.getMusicDetails() == null ? null : file.getMusicDetails().lyrics(), file.getVersion(),
					file.getMusicDetails() != null && Boolean.TRUE.equals(file.getMusicDetails().coverPending()));
		}
	}

	public PageResult<Entry> search(String keyword, int page) {
		return PageResult.of(files.searchMusic(keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT),
				PageRequest.of(Math.max(0, page), 12)).map(Entry::of));
	}

	public String lyrics(String fileName) {
		return files.findByFileName(fileName).filter(MusicService::audio).map(FileMetadata::getMusicDetails)
				.map(MusicDetails::lyrics).orElse("");
	}

	public List<Track> home() {
		return files.findByIsDeletedFalseAndMusicPositionIsNotNullOrderByMusicPosition().stream().map(Track::from)
				.toList();
	}

	@Transactional
	public Entry save(long id, MusicDetails details, boolean initializeOnly, Long expectedVersion) {
		var file = files.findById(id).filter(MusicService::audio)
				.orElseThrow(() -> new BusinessException("Select an uploaded audio file"));
		if (expectedVersion != null && !expectedVersion.equals(file.getVersion()))
			throw new BusinessException(409, "Track changed, refresh the music library");
		var current = file.getMusicDetails();
		if (initializeOnly && current != null) {
			if (!Boolean.TRUE.equals(current.coverPending()) || file.getMusicCover() != null
					|| details.coverId() == null)
				return Entry.of(file);
			// Only complete an interrupted import. Never overwrite manually edited fields.
			details = new MusicDetails(current.title(), current.artist(), current.album(), current.duration(),
					current.peaks(), details.coverId(), current.lyrics(), false);
		}
		var cover = details.coverId() == null
				? null
				: files.findById(details.coverId())
						.filter(f -> !Boolean.TRUE.equals(f.getIsDeleted())
								&& List.of("image/jpeg", "image/png", "image/webp").contains(f.getFileType()))
						.orElseThrow(() -> new BusinessException("Select an uploaded cover image"));
		file.setMusicCover(cover);
		file.setMusicDetails(new MusicDetails(details.title(), details.artist(), details.album(), details.duration(),
				details.peaks(), details.coverId(), details.lyrics(),
				initializeOnly && cover == null && Boolean.TRUE.equals(details.coverPending())));
		files.flush();
		return Entry.of(file);
	}

	@Transactional
	public List<Track> updateHome(List<Long> ids) {
		if (ids.size() > 50 || ids.stream().distinct().count() != ids.size()
				|| ids.stream().anyMatch(java.util.Objects::isNull))
			throw new BusinessException("Choose up to 50 distinct tracks");
		files.clearMusicPositions();
		var tracks = files.findAllById(ids).stream().filter(MusicService::audio)
				.collect(Collectors.toMap(FileMetadata::getId, f -> f));
		if (tracks.size() != ids.size())
			throw new BusinessException("Select uploaded audio files");
		for (int i = 0; i < ids.size(); i++)
			tracks.get(ids.get(i)).setMusicPosition(i);
		return ids.stream().map(tracks::get).map(Track::from).toList();
	}

	private static boolean audio(FileMetadata file) {
		return !Boolean.TRUE.equals(file.getIsDeleted()) && file.getFileType().startsWith("audio/");
	}
}
