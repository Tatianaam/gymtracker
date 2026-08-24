import React, { useContext, useEffect, useState } from "react";
import { auth, db } from "../firebase.js";
import { signOut } from "firebase/auth";
import { collection, getDocs, query, where } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import { useNavigate } from "react-router-dom";
import "../App.css";

const getWorkoutTime = (workout) => {
  if (workout.createdAt?.toDate) return workout.createdAt.toDate().getTime();
  if (workout.createdAt) return new Date(workout.createdAt).getTime();
  return new Date(`${workout.date || "1970-01-01"}T${workout.time || "00:00:00"}`).getTime();
};

function Dashboard() {
  const { user } = useContext(AuthContext);
  const navigate = useNavigate();
  const [showHistory, setShowHistory] = useState(false);
  const [workouts, setWorkouts] = useState([]);
  const [continueWorkout, setContinueWorkout] = useState(null);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [historyError, setHistoryError] = useState("");

  const isAdmin = user?.email === "tatiana28am@gmail.com";

  const handleLogout = async () => {
    await signOut(auth);
  };

  useEffect(() => {
    const loadContinueWorkout = async () => {
      try {
        const workoutQuery = query(
          collection(db, "workouts"),
          where("userId", "==", user.uid)
        );
        const snapshot = await getDocs(workoutQuery);
        const latestWorkout = snapshot.docs
          .map((workoutDoc) => ({ id: workoutDoc.id, ...workoutDoc.data() }))
          .sort((first, second) => getWorkoutTime(second) - getWorkoutTime(first))[0];
        const canContinue = latestWorkout &&
          latestWorkout.complete !== true &&
          ["planned", "in-progress"].includes(latestWorkout.status);

        setContinueWorkout(canContinue ? latestWorkout : null);
      } catch (error) {
        console.error("Error loading workout to continue:", error);
      }
    };

    if (user?.uid) loadContinueWorkout();
  }, [user?.uid]);

  const loadWorkoutHistory = async () => {
    setShowHistory(true);
    setLoadingHistory(true);
    setHistoryError("");

    try {
      const workoutQuery = query(
        collection(db, "workouts"),
        where("userId", "==", user.uid)
      );
      const snapshot = await getDocs(workoutQuery);
      const previousWorkouts = snapshot.docs
        .map((workoutDoc) => ({ id: workoutDoc.id, ...workoutDoc.data() }))
        .sort((first, second) => getWorkoutTime(second) - getWorkoutTime(first))
        .slice(0, 3);

      setWorkouts(previousWorkouts);
    } catch (error) {
      console.error("Error loading workout history:", error);
      setHistoryError("Could not load workout history.");
    } finally {
      setLoadingHistory(false);
    }
  };

  return (
    <div className="dashboard">
      <nav className="navbar">
        <div className="navbar-user">
          <p className="welcome-message">Welcome</p>
          <p className="user-email">{user?.email}</p>
          <div className="navbar-actions">
            {isAdmin && <span className="admin-badge">👑 Admin</span>}
            <button onClick={handleLogout}>Logout</button>
          </div>
        </div>
      </nav>

      <div className="content">
        <div className="quick-actions">
          <button onClick={() => navigate("/workout")}>➕ New Workout</button>
          {continueWorkout && (
            <button
              onClick={() => navigate(`/workout/${continueWorkout.id}/current`, {
                state: { showStartPrompt: true },
              })}
            >
              ▶️ Continue Workout
            </button>
          )}
          <button onClick={loadWorkoutHistory}>📖 Previous Workouts</button>
          <button onClick={() => navigate("/profile")}>👤 Profile</button>
          {isAdmin && (
            <button onClick={() => navigate("/import")}>📋 Import from Telegram</button>
          )}
        </div>
      </div>

      {showHistory && (
        <div className="history-overlay" onClick={() => setShowHistory(false)}>
          <section
            className="history-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="history-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="history-header">
              <h2 id="history-title">Previous Workouts</h2>
              <button
                onClick={() => setShowHistory(false)}
                className="history-close"
                aria-label="Close previous workouts"
              >
                ✕
              </button>
            </div>

            {loadingHistory ? (
              <p className="history-message">Loading workouts...</p>
            ) : historyError ? (
              <p className="history-message history-error">{historyError}</p>
            ) : workouts.length === 0 ? (
              <p className="history-message">No previous workouts found.</p>
            ) : (
              <div className="history-list">
                {workouts.map((workout, index) => (
                  <article className="history-workout" key={workout.id}>
                    <div className="history-workout-title">
                      <h3>{workout.date || `Workout ${index + 1}`}</h3>
                      <span>{workout.time}</span>
                    </div>
                    {(workout.exercises || []).map((exercise, exerciseIndex) => (
                      <div className="history-exercise" key={`${workout.id}-${exerciseIndex}`}>
                        <strong>{exercise.name}</strong>
                        <div className="history-execution-values" aria-label={`Sets for ${exercise.name}`}>
                          {(exercise.sets || []).map((set, setIndex) => (
                            <span className="history-execution-value" key={setIndex}>
                              {set.reps ?? "-"} - {set.weight ?? "-"}
                            </span>
                          ))}
                        </div>
                      </div>
                    ))}
                  </article>
                ))}
              </div>
            )}
          </section>
        </div>
      )}
    </div>
  );
}

export default Dashboard;