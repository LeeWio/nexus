package space.nebula.nexus.payload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serializable;
import java.util.Set;

/**
 * Public display metadata. An empty object clears all fields on an update.
 */
public record EntryContext(Mood mood, @Valid Place place, @Valid Weather weather) implements Serializable {

	public enum Mood {
		HAPPY, CALM, FOCUSED, TIRED, SAD
	}

	public enum PlacePrecision {
		CITY, VENUE
	}

	public record Place(@NotNull PlacePrecision precision, @NotBlank @Size(max = 100) String label,
			@Pattern(regexp = "[0-9]{6}") String adcode) implements Serializable {
		private static final Set<String> MUNICIPALITIES = Set.of("11", "12", "31", "50");

		public Place {
			label = label == null ? null : label.strip();
			// A city-only selection must not retain a district code.
			if (precision == PlacePrecision.CITY && adcode != null && adcode.matches("[0-9]{6}")) {
				String province = adcode.substring(0, 2);
				adcode = MUNICIPALITIES.contains(province) ? province + "0000" : adcode.substring(0, 4) + "00";
			}
		}
	}

	public enum WeatherSource {
		AMAP, MANUAL
	}

	public record Weather(@NotBlank @Size(max = 40) String condition, @Min(-100) @Max(80) Integer temperatureC,
			@NotNull WeatherSource source,
			@Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}") String observedAt)
			implements
				Serializable {
		public Weather {
			condition = condition == null ? null : condition.strip();
		}
	}
}
