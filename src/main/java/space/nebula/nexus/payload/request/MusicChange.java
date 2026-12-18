package space.nebula.nexus.payload.request;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.Valid;
import space.nebula.nexus.payload.ArticleMusic;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * A missing property leaves the saved queue alone. An explicit JSON null clears
 * it.
 */
public record MusicChange(@Valid @JsonValue ArticleMusic value) {
	public static final class Reader extends ValueDeserializer<MusicChange> {
		@Override
		public MusicChange deserialize(JsonParser parser, DeserializationContext context) {
			return new MusicChange(context.readValue(parser, ArticleMusic.class));
		}

		@Override
		public MusicChange getNullValue(DeserializationContext context) {
			return new MusicChange(null);
		}

		@Override
		public MusicChange getAbsentValue(DeserializationContext context) {
			return null;
		}
	}
}
