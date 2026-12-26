package space.nebula.nexus.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import space.nebula.nexus.payload.MusicDetails;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

@Getter
@Setter
@Entity
@Table(name = "sys_file")
@BatchSize(size = 50)
public class FileMetadata extends BaseEntity {
	@Version
	@Column(nullable = false)
	private Long version = 0L;

	@Column(name = "file_name", nullable = false, length = 100)
	private String fileName;

	@Column(name = "original_name", nullable = false, length = 255)
	private String originalName;

	@Column(name = "file_url", nullable = false, length = 500)
	private String fileUrl;

	@Column(name = "file_size", nullable = false)
	private Long fileSize;

	@Column(name = "file_type", nullable = false, length = 100)
	private String fileType;

	@Column(name = "thumbnail_url", length = 500)
	private String thumbnailUrl;

	@Column(name = "width")
	private Integer width;

	@Column(name = "height")
	private Integer height;

	@Column(name = "file_hash", length = 64)
	private String fileHash;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "music_details", columnDefinition = "json")
	private MusicDetails musicDetails;

	@lombok.Setter(lombok.AccessLevel.NONE)
	@Column(name = "music_search", length = 602)
	private String musicSearch;

	public void setMusicDetails(MusicDetails details) {
		this.musicDetails = details;
		this.musicSearch = details == null
				? null
				: java.util.stream.Stream.of(details.title(), details.artist(), details.album())
						.filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining("\n"));
	}

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "music_cover_id")
	private FileMetadata musicCover;

	@Column(name = "music_position")
	private Integer musicPosition;

	@Column(name = "retain_on_cleanup", nullable = false)
	private boolean retainOnCleanup;

	@Column(name = "reference_count", nullable = false)
	private Integer referenceCount = 1;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "uploader_id")
	private User uploader;
}
