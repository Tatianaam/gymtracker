export const serializeWorkoutExercise = (exercise = {}) => ({
  id: exercise.id || null,
  name: exercise.name,
  url: exercise.url || "",
  executionIds: Array.isArray(exercise.executionIds) ? exercise.executionIds : [],
  sets: Array.isArray(exercise.sets)
    ? exercise.sets.map((set) => ({
        weight: Number(set?.weight) || 0,
        reps: Number(set?.reps) || 0,
        duration: Number(set?.duration) || 0,
        notes: set?.notes || "",
      }))
    : [],
});

export const normalizeWorkoutExercises = (workout = {}) => ({
  ...workout,
  exercises: Array.isArray(workout.exercises)
    ? workout.exercises.map((exercise) => ({
        ...exercise,
        sets: Array.isArray(exercise.sets) ? exercise.sets : [],
      }))
    : [],
});

export const dedupeExecutionHistory = (entries = []) => {
  const seen = new Set();

  return entries.filter((entry) => {
    const signature = JSON.stringify({
      id: entry?.id || entry?.exerciseId || null,
      name: entry?.name || entry?.exerciseName || null,
      completedAt: entry?.completedAt?.toDate
        ? entry.completedAt.toDate().toISOString()
        : entry?.completedAt || entry?.createdAt || null,
      sets: Array.isArray(entry?.sets)
        ? entry.sets.map((set) => ({
            weight: Number(set?.weight) || 0,
            reps: Number(set?.reps) || 0,
            duration: Number(set?.duration) || 0,
            notes: set?.notes || "",
          }))
        : [],
    });

    if (seen.has(signature)) {
      return false;
    }

    seen.add(signature);
    return true;
  });
};
