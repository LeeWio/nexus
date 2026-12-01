package space.nebula.nexus.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import space.nebula.nexus.payload.FitnessJournal;
import space.nebula.nexus.payload.FitnessJournal.Exercise;
import space.nebula.nexus.payload.FitnessJournal.Measurement;
import space.nebula.nexus.payload.FitnessJournal.Workout;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FitnessJournalService {

	private static final String INSERT_MEASUREMENT = """
			INSERT INTO blog_fitness_measurement
			(measured_on, weight, body_fat, skeletal_muscle, waist, note) VALUES (?, ?, ?, ?, ?, ?)
			""";
	private static final String INSERT_WORKOUT = """
			INSERT INTO blog_fitness_workout
			(scheduled_on, title, state, duration_minutes, note, exercises) VALUES (?, ?, ?, ?, ?, ?)
			""";
	private final JdbcTemplate jdbc;
	private final ObjectMapper json;

	@Transactional(readOnly = true)
	public FitnessJournal read(boolean includeNotes) {
		var measurements = jdbc.query("""
				SELECT measured_on, weight, body_fat, skeletal_muscle, waist, note
				FROM blog_fitness_measurement ORDER BY measured_on
				""",
				(rs, row) -> new Measurement(rs.getObject("measured_on", LocalDate.class), rs.getBigDecimal("weight"),
						rs.getBigDecimal("body_fat"), rs.getBigDecimal("skeletal_muscle"), rs.getBigDecimal("waist"),
						includeNotes ? rs.getString("note") : null));
		var workouts = jdbc.query("""
				SELECT scheduled_on, title, state, duration_minutes, note, exercises
				FROM blog_fitness_workout ORDER BY scheduled_on
				""", (rs, row) -> new Workout(rs.getObject("scheduled_on", LocalDate.class), rs.getString("title"),
				FitnessJournal.State.valueOf(rs.getString("state")), rs.getObject("duration_minutes", Integer.class),
				includeNotes ? rs.getString("note") : null, decodeExercises(rs.getString("exercises"))));
		return new FitnessJournal(measurements, workouts);
	}

	public void addMeasurement(Measurement entry) {
		writeMeasurement(entry, "");
	}

	public void saveWorkout(Workout entry) {
		writeWorkout(entry, """
				AS incoming ON DUPLICATE KEY UPDATE
				title = incoming.title, state = incoming.state, duration_minutes = incoming.duration_minutes,
				note = incoming.note, exercises = incoming.exercises
				""");
	}

	public boolean checkIn(LocalDate date) {
		return jdbc.update("""
				UPDATE blog_fitness_workout SET state = 'complete'
				WHERE scheduled_on = ? AND state <> 'rest'
				""", date) > 0;
	}

	@Transactional
	public void importJournal(FitnessJournal.Import entries) {
		entries.measurements().stream().sorted(Comparator.comparing(Measurement::date))
				.forEach(entry -> writeMeasurement(entry, "ON DUPLICATE KEY UPDATE measured_on = measured_on"));
		entries.workouts().stream().sorted(Comparator.comparing(Workout::date))
				.forEach(entry -> writeWorkout(entry, "ON DUPLICATE KEY UPDATE scheduled_on = scheduled_on"));
	}

	private void writeMeasurement(Measurement entry, String onDuplicate) {
		jdbc.update(INSERT_MEASUREMENT + onDuplicate, entry.date(), entry.weight(), entry.bodyFat(),
				entry.skeletalMuscle(), entry.waist(), Objects.toString(entry.note(), ""));
	}

	private void writeWorkout(Workout entry, String onDuplicate) {
		jdbc.update(INSERT_WORKOUT + onDuplicate, entry.date(), entry.title().trim(), entry.state().name(),
				entry.state() == FitnessJournal.State.rest ? null : entry.durationMinutes(),
				Objects.toString(entry.note(), ""), encodeExercises(entry.exercises()));
	}

	private List<Exercise> decodeExercises(String value) {
		try {
			return json.readValue(value, new TypeReference<>() {
			});
		} catch (JsonProcessingException exception) {
			throw new IllegalStateException("Invalid saved workout exercises", exception);
		}
	}

	private String encodeExercises(List<Exercise> exercises) {
		try {
			return json.writeValueAsString(exercises);
		} catch (JsonProcessingException exception) {
			throw new IllegalArgumentException("Invalid workout exercises", exception);
		}
	}
}
