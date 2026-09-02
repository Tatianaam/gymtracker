import React, { useContext, useEffect, useState } from "react";
import {
  addDoc,
  collection,
  doc,
  getDoc,
  getDocs,
  query,
  setDoc,
  where,
} from "firebase/firestore";
import { useLocation, useNavigate, useParams } from "react-router-dom";
import { AuthContext } from "../AuthContext.js";
import { db } from "../firebase.js";
import SetLogger from "./SetLogger.js";
import { dedupeExecutionHistory, serializeWorkoutExercise } from "../workoutStorage.js";
import "../styles/WorkoutPage.css";

const getWorkoutTime = (workout) => {
  if (workout.createdAt?.toDate) return workout.createdAt.toDate().getTime();
  if (workout.createdAt) return new Date(workout.createdAt).getTime();
  return new Date(`${workout.date || "1970-01-01"}T${workout.time || "00:00:00"}`).getTime();
};

function CurrentWorkoutPage() {
  const { user } = useContext(AuthContext);
  const { workoutId } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const [workout, setWorkout] = useState(null);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [activeSetIndex, setActiveSetIndex] = useState(0);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [resting, setResting] = useState(false);
  const [restSeconds, setRestSeconds] = useState(0);
  const [timerStartedForSet, setTimerStartedForSet] = useState(false);
  const [completed, setCompleted] = useState(false);
  const [lastExecutions, setLastExecutions] = useState([]);
  const [loadingLastExecution, setLoadingLastExecution] = useState(false);
  const [showStartPrompt, setShowStartPrompt] = useState(
    location.state?.showStartPrompt === true
  );
  const lastExecutionSets = lastExecutions.slice(0, 2).map((execution, index) => ({
    label: index === 0 ? "Latest workout" : "Previous workout",
    sets: Array.isArray(execution?.sets) ? execution.sets : [],
  }));
  const currentExercise = workout?.exercises?.[currentIndex];

  const saveExerciseExecution = async (exercise) => {
    if (!exercise || !user?.uid) return;

    const executionDoc = {
      userId: user.uid,
      workoutId: workoutId,
      exerciseId: exercise.id || null,
      exerciseName: exercise.name?.trim() || "",
      sets: (exercise.sets || []).map((set) => ({
        weight: Number(set.weight) || 0,
        reps: Number(set.reps) || 0,
        duration: Number(set.duration) || 0,
        notes: set.notes || "",
      })),
      completedAt: new Date(),
      createdAt: new Date(),
    };

    const savedExecution = await addDoc(collection(db, "exerciseExecutions"), executionDoc);
    const currentWorkoutRef = doc(db, "workouts", workoutId);
    const workoutSnapshot = await getDoc(currentWorkoutRef);
    const currentWorkout = workoutSnapshot.data() || {};
    const currentExercises = Array.isArray(currentWorkout.exercises) ? currentWorkout.exercises : [];
    const matchingExercise = currentExercises.find((entry) => {
      if (exercise.id) return entry.id === exercise.id;
      return (entry.name || "").toLowerCase() === (exercise.name || "").toLowerCase();
    });

    if (matchingExercise) {
      const existingExecutionIds = Array.isArray(matchingExercise.executionIds)
        ? matchingExercise.executionIds
        : [];
      await setDoc(
        currentWorkoutRef,
        {
          exercises: currentExercises.map((entry) =>
            entry.id === matchingExercise.id ||
            ((entry.name || "").toLowerCase() === (matchingExercise.name || "").toLowerCase() && !entry.id && exercise.id)
              ? { ...entry, executionIds: [...existingExecutionIds, savedExecution.id] }
              : entry
          ),
        },
        { merge: true }
      );
    }
  };
  const currentExerciseId = currentExercise?.id;
  const currentExerciseName = currentExercise?.name?.trim().toLowerCase();

  const sortByCompletedAtDesc = (first, second) => {
    const firstTime = first?.completedAt?.toDate
      ? first.completedAt.toDate().getTime()
      : new Date(first?.completedAt || 0).getTime();
    const secondTime = second?.completedAt?.toDate
      ? second.completedAt.toDate().getTime()
      : new Date(second?.completedAt || 0).getTime();

    return secondTime - firstTime;
  };

  useEffect(() => {
    if (!resting) return undefined;

    const interval = setInterval(() => {
      setRestSeconds((seconds) => seconds + 1);
    }, 1000);

    return () => clearInterval(interval);
  }, [resting]);

  useEffect(() => {
    const loadWorkout = async () => {
      try {
        const workoutSnapshot = await getDoc(doc(db, "workouts", workoutId));
        if (workoutSnapshot.exists()) {
          const data = workoutSnapshot.data();
          const normalizedExercises = (data.exercises || []).map((exercise) => ({
            ...exercise,
            sets: Array.isArray(exercise.sets) ? exercise.sets : [],
          }));
          setWorkout({ ...data, exercises: normalizedExercises });
          setCurrentIndex(data.currentExerciseIndex || 0);
        }
      } finally {
        setLoading(false);
      }
    };

    loadWorkout();
  }, [workoutId]);

  useEffect(() => {
    if (completed) {
      const timeoutId = setTimeout(() => {
        navigate("/");
      }, 1200);

      return () => clearTimeout(timeoutId);
    }

    return undefined;
  }, [completed, navigate]);

  useEffect(() => {
    if ((!currentExerciseId && !currentExerciseName) || !user?.uid) return undefined;

    const loadLastExecution = async () => {
      setLoadingLastExecution(true);
      setLastExecutions([]);

      try {
        let executionQuery;

        if (currentExerciseId) {
          executionQuery = query(
            collection(db, "exerciseExecutions"),
            where("userId", "==", user.uid),
            where("exerciseId", "==", currentExerciseId)
          );
        } else {
          executionQuery = query(
            collection(db, "exerciseExecutions"),
            where("userId", "==", user.uid),
            where("exerciseName", "==", currentExerciseName)
          );
        }

        const snapshot = await getDocs(executionQuery);
        const executionMatches = dedupeExecutionHistory(
          snapshot.docs
            .map((docSnapshot) => docSnapshot.data())
            .sort(sortByCompletedAtDesc)
        ).slice(0, 2);

        if (executionMatches.length > 0) {
          setLastExecutions(executionMatches);
          return;
        }

        const workoutQuery = query(
          collection(db, "workouts"),
          where("userId", "==", user.uid)
        );
        const previousSnapshot = await getDocs(workoutQuery);
        const previousWorkouts = previousSnapshot.docs
          .map((workoutDoc) => ({ id: workoutDoc.id, ...workoutDoc.data() }))
          .filter((previousWorkout) => previousWorkout.id !== workoutId)
          .sort((first, second) => getWorkoutTime(second) - getWorkoutTime(first));

        const matchingExecutions = dedupeExecutionHistory(
          previousWorkouts
            .flatMap((previousWorkout) =>
              (previousWorkout.exercises || []).filter((previousExercise) =>
                currentExerciseId && previousExercise.id
                  ? previousExercise.id === currentExerciseId
                  : previousExercise.name?.trim().toLowerCase() === currentExerciseName
              )
            )
        ).slice(0, 2);

        setLastExecutions(matchingExecutions);
      } catch (error) {
        console.error("Error loading last exercise execution:", error);
      } finally {
        setLoadingLastExecution(false);
      }
    };

    loadLastExecution();
    return undefined;
  }, [currentExerciseId, currentExerciseName, user?.uid, workoutId]);

  const updateSet = (setIndex, setData) => {
    setWorkout((currentWorkout) => ({
      ...currentWorkout,
      exercises: currentWorkout.exercises.map((exercise, exerciseIndex) =>
        exerciseIndex === currentIndex
          ? {
              ...exercise,
              sets: exercise.sets.map((set, index) =>
                index === setIndex ? setData : set
              ),
            }
          : exercise
      ),
    }));
  };

  const finishSet = (setIndex) => {
    if (setIndex !== activeSetIndex || !currentExercise) return;
    setTimerStartedForSet(false);

    if (setIndex < currentExercise.sets.length - 1) {
      const nextSetIndex = setIndex + 1;
      setActiveSetIndex(nextSetIndex);
      setRestSeconds(0);
      setResting(true);
      setTimeout(() => {
        document
          .getElementById(`set-${currentIndex}-${nextSetIndex}`)
          ?.scrollIntoView({ behavior: "smooth", block: "start" });
      }, 0);
      return;
    }

    if (currentIndex < exercises.length - 1) {
      saveExerciseExecution(currentExercise);
      const nextExerciseIndex = currentIndex + 1;
      setCurrentIndex(nextExerciseIndex);
      setActiveSetIndex(0);
      setRestSeconds(0);
      setResting(true);
      saveProgress(nextExerciseIndex);
    } else {
      saveExerciseExecution(currentExercise);
      setResting(false);
      setRestSeconds(0);
      setTimerStartedForSet(false);
      finishWorkout();
    }
  };

  const startNextSet = () => {
    setResting(false);
    setTimerStartedForSet(true);
    document
      .getElementById(`set-${currentIndex}-${activeSetIndex}`)
      ?.scrollIntoView({ behavior: "smooth", block: "start" });
  };

  const startFirstSet = () => {
    setShowStartPrompt(false);
    startNextSet();
  };

  const addSet = () => {
    setWorkout((currentWorkout) => ({
      ...currentWorkout,
      exercises: currentWorkout.exercises.map((exercise, exerciseIndex) =>
        exerciseIndex === currentIndex
          ? {
              ...exercise,
              sets: [
                ...exercise.sets,
                { weight: 0, reps: 0, duration: 0, notes: "" },
              ],
            }
          : exercise
      ),
    }));
  };

  const removeSet = (setIndex) => {
    setWorkout((currentWorkout) => ({
      ...currentWorkout,
      exercises: currentWorkout.exercises.map((exercise, exerciseIndex) =>
        exerciseIndex === currentIndex
          ? { ...exercise, sets: exercise.sets.filter((_, index) => index !== setIndex) }
          : exercise
      ),
    }));
  };

  const handleDeleteSet = async (setIndex) => {
    if (setIndex !== activeSetIndex || !currentExercise) {
      removeSet(setIndex);
      return;
    }

    const updatedExercises = exercises.map((exercise, exerciseIndex) =>
      exerciseIndex === currentIndex
        ? { ...exercise, sets: exercise.sets.filter((_, index) => index !== setIndex) }
        : exercise
    );

    setTimerStartedForSet(false);
    setRestSeconds(0);

    if (setIndex < currentExercise.sets.length - 1) {
      setWorkout((currentWorkout) => ({
        ...currentWorkout,
        exercises: updatedExercises,
      }));
      setActiveSetIndex(setIndex);
      setResting(true);
      await setDoc(
        doc(db, "workouts", workoutId),
        { ...workout, exercises: updatedExercises },
        { merge: true }
      );
      return;
    }

    if (currentIndex < exercises.length - 1) {
      const nextExerciseIndex = currentIndex + 1;
      const updatedWorkout = {
        ...workout,
        exercises: updatedExercises,
        currentExerciseIndex: nextExerciseIndex,
        status: "in-progress",
        complete: false,
      };

      setWorkout(updatedWorkout);
      setCurrentIndex(nextExerciseIndex);
      setActiveSetIndex(0);
      setResting(true);
      await setDoc(doc(db, "workouts", workoutId), updatedWorkout, { merge: true });
      return;
    }

    const completedWorkout = {
      ...workout,
      exercises: updatedExercises,
      status: "completed",
      complete: true,
      completedAt: new Date(),
    };

    if (updatedExercises[currentIndex]) {
      saveExerciseExecution(updatedExercises[currentIndex]);
    }

    setWorkout(completedWorkout);
    setResting(false);
    setRestSeconds(0);
    setTimerStartedForSet(false);
    await setDoc(doc(db, "workouts", workoutId), completedWorkout, { merge: true });
    setCompleted(true);
  };

  const saveProgress = async (nextIndex = currentIndex) => {
    setSaving(true);
    try {
      const workoutSummary = {
        ...workout,
        exercises: (workout.exercises || []).map((exercise) => serializeWorkoutExercise(exercise)),
        currentExerciseIndex: nextIndex,
        status: "in-progress",
        complete: false,
      };

      await setDoc(doc(db, "workouts", workoutId), workoutSummary, { merge: true });
      setCurrentIndex(nextIndex);
    } finally {
      setSaving(false);
    }
  };

  const finishWorkout = async () => {
    setSaving(true);
    try {
      const completedWorkout = {
        ...workout,
        exercises: (workout.exercises || []).map((exercise) => serializeWorkoutExercise(exercise)),
        status: "completed",
        complete: true,
        completedAt: new Date(),
      };

      await setDoc(doc(db, "workouts", workoutId), completedWorkout, { merge: true });
      setResting(false);
      setRestSeconds(0);
      setTimerStartedForSet(false);
      setCompleted(true);
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <div className="loading">Loading...</div>;
  if (!workout || workout.userId !== user?.uid) {
    return <div className="loading">Workout not found.</div>;
  }

  const exercises = workout.exercises || [];

  return (
    <div className="workout-container current-workout-page">
      {showStartPrompt && currentExercise && (
        <div className="rest-overlay" role="dialog" aria-modal="true" aria-label="Start workout">
          <div className="rest-panel start-prompt-panel">
            <strong>Ready to start?</strong>
            <p>Your first set is ready.</p>
            <button onClick={startFirstSet} className="start-next-set-btn">
              ▶️ Start First Set
            </button>
            <button onClick={() => navigate("/")} className="start-prompt-cancel">
              Back to Dashboard
            </button>
          </div>
        </div>
      )}
      {completed && (
        <div className="rest-overlay completion-overlay" role="dialog" aria-label="Workout complete">
          <div className="rest-panel completion-panel">
            <strong>✓ Workout Complete</strong>
            <p>Workout saved</p>
            <button onClick={() => navigate("/")} className="start-next-set-btn">
              Back to Dashboard
            </button>
          </div>
        </div>
      )}
      {!completed && resting && (
        <div className="rest-overlay" role="dialog" aria-label="Rest timer">
          <div className="rest-panel">
            <p>Rest timer</p>
            <strong>
              {Math.floor(restSeconds / 60)}:{String(restSeconds % 60).padStart(2, "0")}
            </strong>
            <button onClick={startNextSet} className="start-next-set-btn">
              ▶️ Start Next Set
            </button>
          </div>
        </div>
      )}
      <nav className="navbar">
        <h1>▶️ Current Workout</h1>
        <button onClick={() => navigate("/")} className="back-btn">
          Exit
        </button>
      </nav>

      <main className="workout-content">
        <div className="workout-header">
          <span className="date-label">📅 {workout.date}</span>
          <span className="time-label">⏱️ {workout.time}</span>
        </div>

        {currentIndex > 0 && (
          <section className="exercise-queue previous-exercises">
            <h2>Previous</h2>
            {exercises.slice(0, currentIndex).map((exercise) => (
              <span key={exercise.name}>{exercise.name}</span>
            ))}
          </section>
        )}

        {currentExercise ? (
          <section className="exercise-card current-exercise-card">
            <div className="exercise-header">
              <div>
                <p className="current-label">Current exercise</p>
                <h2>{currentExercise.name}</h2>
              </div>
              <strong>{currentExercise.sets.length} sets</strong>
            </div>

            <div className="sets-list">
              {currentExercise.sets.map((set, setIndex) => (
                <SetLogger
                  key={setIndex}
                  set={set}
                  setIndex={setIndex}
                  exerciseIndex={currentIndex}
                  onUpdate={(_, index, setData) => updateSet(index, setData)}
                  onDelete={(_, setIndex) => handleDeleteSet(setIndex)}
                  onFinishSet={finishSet}
                  isCurrentSet={setIndex === activeSetIndex}
                  setId={`set-${currentIndex}-${setIndex}`}
                  startTimer={timerStartedForSet && setIndex === activeSetIndex}
                  isExecuting
                  isWorkoutComplete={completed}
                  lastExecutionSets={lastExecutionSets}
                  loadingLastExecution={loadingLastExecution}
                />
              ))}
            </div>
            <button onClick={addSet} className="add-set-btn">➕ Add Set</button>
          </section>
        ) : (
          <p className="empty-state">No exercises in this workout.</p>
        )}

        {currentIndex < exercises.length - 1 && (
          <section className="exercise-queue next-exercises">
            <h2>Up Next</h2>
            {exercises.slice(currentIndex + 1).map((exercise) => (
              <span key={exercise.name}>{exercise.name}</span>
            ))}
          </section>
        )}

      </main>
    </div>
  );
}

export default CurrentWorkoutPage;