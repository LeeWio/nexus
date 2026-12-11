package space.nebula.nexus.payload.response;

import space.nebula.nexus.payload.EntryContext;
import com.fasterxml.jackson.annotation.JsonFormat;
import space.nebula.nexus.enums.MomentVisibility;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

public record MomentResponse(Long id, String content, String stockSymbol, Long likesCount, Long commentsCount,
		MomentVisibility visibility, String authorName, String authorAvatar, List<MomentImageResponse> images,
		List<MomentTopicResponse> topics,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss'Z'", timezone = "UTC") LocalDateTime createdAt,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss'Z'", timezone = "UTC") LocalDateTime updatedAt,
		MomentXSyncResponse xSync, EntryContext entryContext) implements Serializable {
	public MomentResponse(Long id, String content, String stockSymbol, Long likesCount, Long commentsCount,
			MomentVisibility visibility, String authorName, String authorAvatar, List<MomentImageResponse> images,
			List<MomentTopicResponse> topics, LocalDateTime createdAt, LocalDateTime updatedAt,
			MomentXSyncResponse xSync) {
		this(id, content, stockSymbol, likesCount, commentsCount, visibility, authorName, authorAvatar, images, topics,
				createdAt, updatedAt, xSync, null);
	}
}
