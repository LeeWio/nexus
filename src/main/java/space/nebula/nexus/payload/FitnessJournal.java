package space.nebula.nexus.payload;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record FitnessJournal(List<@NotNull @Valid Measurement> measurements, List<@NotNull @Valid Workout> workouts) {

	public record Import(@NotNull @Size(max = 2000) List<@NotNull @Valid Measurement> measurements,
			@NotNull @Size(max = 3000) List<@NotNull @Valid Workout> workouts) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Measurement(@NotNull @PastOrPresent LocalDate date,
			@Positive @Digits(integer = 6, fraction = 2) BigDecimal weight,
			@Positive @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal bodyFat,
			@Positive @Digits(integer = 6, fraction = 2) BigDecimal skeletalMuscle,
			@Positive @Digits(integer = 6, fraction = 2) BigDecimal waist, @Size(max = 280) String note) {

		@JsonIgnore
		@AssertTrue(message = "Enter at least one body measurement")
		public boolean isReadingPresent() {
			return weight != null || bodyFat != null || skeletalMuscle != null || waist != null;
		}
	}

	public enum State {
		planned, inProgress, complete, skipped, rest
	}

	public record Exercise(@NotBlank @Size(max = 100) String id, @NotBlank @Size(max = 80) String name,
			@NotNull @Positive Integer sets, @NotNull @Positive Integer reps) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Workout(@NotNull LocalDate date, @NotNull @Size(max = 80) String title, @NotNull State state,
			@Positive @Max(1440) Integer durationMinutes, @Size(max = 280) String note,
			@NotNull @Size(max = 100) List<@NotNull @Valid Exercise> exercises) {

		@JsonIgnore
		@AssertTrue(message = "Workout needs a weekday and a title unless it is a rest day")
		public boolean isScheduleValid() {
			return date != null && date.getDayOfWeek().getValue() <= 5
					&& (state == State.rest || (title != null && !title.isBlank()));
		}
	}
}
