import React, { useState, useContext, useEffect } from "react";
import { db } from "../firebase.js";
import { doc, setDoc, getDoc } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import { useNavigate, useParams } from "react-router-dom";
import ExercisePicker from "./ExercisePicker.js";
import SetLogger from "./SetLogger.js";
import TrainerMessageParser from "./TrainerMessageParser.js";
import { serializeWorkoutExercise } from "../workoutStorage.js";
import "../styles/WorkoutPage.css";

function WorkoutPage() {
    const { user } = useContext(AuthContext);
    const navigate = useNavigate();
    const { workoutId } = useParams();

    const [workout, setWorkout] = useState(null);
    const [exercises, setExercises] = useState([]);
    const [showExercisePicker, setShowExercisePicker] = useState(false);
    const [showTrainerParser, setShowTrainerParser] = useState(false);
    const [saving, setSaving] = useState(false);
    const [loading, setLoading] = useState(!!workoutId);

    // Auto-generate current date/time
    const getCurrentDateTime = () => {
        const now = new Date();
        return {
            date: now.toISOString().split("T")[0],
            time: now.toTimeString().split(" ")[0],
            timestamp: now,
        };
    };

    useEffect(() => {
        if (workoutId) {
            loadWorkout();
        } else {
            // New workout with auto timestamp
            const dateTime = getCurrentDateTime();
            setWorkout({
                userId: user.uid,
                date: dateTime.date,
                time: dateTime.time,
                createdAt: dateTime.timestamp,
                exercises: [],
                complete: false,
            });
        }
    }, [workoutId, user.uid]);

    const loadWorkout = async () => {
        try {
            const workoutDoc = await getDoc(doc(db, "workouts", workoutId));
            if (workoutDoc.exists()) {
                const data = workoutDoc.data();
                setWorkout(data);
                setExercises(data.exercises || []);
            }
        } catch (error) {
            console.error("Error loading workout:", error);
        } finally {
            setLoading(false);
        }
    };

    const addExercise = (exercise) => {
        const newExercise = {
            ...exercise,
            sets: [],
        };
        setExercises([...exercises, newExercise]);
    };

    const addExercisesFromParser = (parsedExercises) => {
        setExercises([...exercises, ...parsedExercises]);
        setShowTrainerParser(false);
    };

    const removeExercise = (index) => {
        setExercises(exercises.filter((_, i) => i !== index));
    };

    const updateSet = (exerciseIndex, setIndex, setData) => {
        const newExercises = [...exercises];
        newExercises[exerciseIndex].sets[setIndex] = setData;
        setExercises(newExercises);
    };

    const addSet = (exerciseIndex) => {
        const newExercises = [...exercises];
        newExercises[exerciseIndex].sets.push({
            weight: 0,
            reps: 0,
            duration: 0,
            notes: "",
        });
        setExercises(newExercises);
    };

    const removeSet = (exerciseIndex, setIndex) => {
        const newExercises = [...exercises];
        newExercises[exerciseIndex].sets.splice(setIndex, 1);
        setExercises(newExercises);
    };

    const handleSave = async (startWorkout = false) => {
        if (exercises.length === 0) {
            alert("Please add at least one exercise");
            return;
        }

        setSaving(true);
        try {
            const workoutData = {
                userId: user.uid,
                date: workout.date,
                time: workout.time,
                createdAt: workout.createdAt || new Date(),
                exercises: exercises.map((exercise) => serializeWorkoutExercise(exercise)),
                status: startWorkout ? "in-progress" : "planned",
                complete: false,
                currentExerciseIndex: 0,
            };

            let savedWorkoutId = workoutId;
            if (workoutId) {
                await setDoc(doc(db, "workouts", workoutId), workoutData);
            } else {
                savedWorkoutId = `workout_${Date.now()}`;
                await setDoc(doc(db, "workouts", savedWorkoutId), workoutData);
            }

            if (startWorkout) {
                navigate(`/workout/${savedWorkoutId}/current`, {
                    state: { showStartPrompt: true },
                });
            } else {
                alert("Workout saved!");
                navigate("/");
            }
        } catch (error) {
            console.error("Error saving workout:", error);
            alert("Failed to save workout");
        } finally {
            setSaving(false);
        }
    };

    if (loading) {
        return <div className="loading">Loading...</div>;
    }

    if (!workout) {
        return <div className="loading">Loading...</div>;
    }

    return (
        <div className="workout-container">
            <nav className="navbar">
                <h1>💪 Log Workout</h1>
                <button onClick={() => navigate("/")} className="back-btn">
                    ← Back
                </button>
            </nav>

            <div className="workout-content">
                <div className="workout-header">
                    <div className="datetime-display">
                        <span className="date-label">📅 {workout.date}</span>
                        <span className="time-label">⏰ {workout.time}</span>
                    </div>
                </div>

                <div className="exercises-list">
                    <h2>Exercises</h2>

                    {exercises.length === 0 ? (
                        <p className="empty-state">No exercises added yet</p>
                    ) : (
                        exercises.map((exercise, exIndex) => (
                            <div key={exIndex} className="exercise-card">
                                <div className="exercise-header">
                                    <div>
                                        <h3>{exercise.name}</h3>
                                        {exercise.url && (
                                            <a href={exercise.url} target="_blank" rel="noreferrer">
                                                📹 View Video
                                            </a>
                                        )}
                                    </div>
                                    <button
                                        onClick={() => removeExercise(exIndex)}
                                        className="delete-btn"
                                    >
                                        🗑️
                                    </button>
                                </div>

                                <div className="sets-list">
                                    {exercise.sets.map((set, setIndex) => (
                                        // In the SetLogger component, change this line:
                                        <SetLogger
                                            key={setIndex}
                                            set={set}
                                            setIndex={setIndex}
                                            exerciseIndex={exIndex}
                                            onUpdate={updateSet}
                                            onDelete={removeSet}
                                            isExecuting={!!workoutId}  // ← Add this line
                                        />
                                    ))}
                                </div>

                                <button
                                    onClick={() => addSet(exIndex)}
                                    className="add-set-btn"
                                >
                                    ➕ Add Set
                                </button>
                            </div>
                        ))
                    )}
                </div>

                <div className="workout-actions">
                    <button
                        onClick={() => setShowExercisePicker(true)}
                        className="add-exercise-btn"
                    >
                        ➕ Add Exercise
                    </button>
                    <button
                        onClick={() => setShowTrainerParser(true)}
                        className="add-exercise-btn trainer-btn"
                    >
                        📋 From Trainer Msg
                    </button>
                    <button onClick={() => handleSave(false)} disabled={saving} className="save-btn">
                        {saving ? "Saving..." : "💾 Save Workout"}
                    </button>
                    <button
                        onClick={() => handleSave(true)}
                        disabled={saving}
                        className="start-btn"
                    >
                        {saving ? "Saving..." : "▶️ Start Workout"}
                    </button>
                </div>
            </div>

            {showExercisePicker && (
                <ExercisePicker
                    onSelect={(exercise) => {
                        addExercise(exercise);
                        setShowExercisePicker(false);
                    }}
                    onClose={() => setShowExercisePicker(false)}
                />
            )}

            {showTrainerParser && (
                <TrainerMessageParser
                    onParse={addExercisesFromParser}
                    onClose={() => setShowTrainerParser(false)}
                />
            )}
        </div>
    );
}

export default WorkoutPage;