package space.nebula.nexus.payload;

import jakarta.validation.constraints.*;

import java.io.Serializable;
import java.util.List;

public record MusicDetails(@NotBlank @Size(max = 200) String title, @Size(max = 200) String artist,
		@Size(max = 200) String album, @Positive @Max(86400) Double duration,
		@Size(max = 128) List<@NotNull @DecimalMin("0") @DecimalMax("1") Double> peaks, @Positive Long coverId,
		@Size(max = 20000) String lyrics, Boolean coverPending) implements Serializable {
}
