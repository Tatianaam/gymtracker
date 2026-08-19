import React, { useState, useEffect } from "react";
import "../styles/SetLogger.css";

function SetLogger({ set, setIndex, exerciseIndex, onUpdate, onDelete, isExecuting = false }) {
  const [weight, setWeight] = useState(set.weight || 0);
  const [reps, setReps] = useState(set.reps || 0);
  const [duration, setDuration] = useState(set.duration || 0);
  const [notes, setNotes] = useState(set.notes || "");
  const [timerActive, setTimerActive] = useState(false);
  const [timerDisplay, setTimerDisplay] = useState(duration);

  useEffect(() => {
    let interval;
    if (timerActive) {
      interval = setInterval(() => {
        setDuration((prev) => {
          const newDuration = prev + 1;
          setTimerDisplay(newDuration);
          return newDuration;
        });
      }, 1000);
    }
    return () => clearInterval(interval);
  }, [timerActive]);

  const handleUpdate = () => {
    onUpdate(exerciseIndex, setIndex, {
      weight,
      reps,
      duration,
      notes,
    });
  };

  useEffect(() => {
    handleUpdate();
  }, [weight, reps, duration, notes]);

  const formatTime = (seconds) => {
    const mins = Math.floor(seconds / 60);
    const secs = seconds % 60;
    return `${mins}:${secs.toString().padStart(2, "0")}`;
  };

  return (
    <div className="set-logger">
      <div className="set-number">Set {setIndex + 1}</div>

      <div className="set-inputs">
        <div className="input-group">
          <label>Weight (kg)</label>
          <input
            type="number"
            value={weight}
            onChange={(e) => setWeight(Number(e.target.value))}
            placeholder="0"
          />
        </div>

        <div className="input-group">
          <label>Reps</label>
          <input
            type="number"
            value={reps}
            onChange={(e) => setReps(Number(e.target.value))}
            placeholder="0"
          />
        </div>

        {isExecuting && (
          <div className="input-group">
            <label>Duration (s)</label>
            <div className="duration-control">
              <input
                type="number"
                value={duration}
                onChange={(e) => setDuration(Number(e.target.value))}
                placeholder="0"
              />
              <button
                onClick={() => setTimerActive(!timerActive)}
                className={`timer-btn ${timerActive ? "active" : ""}`}
              >
                {timerActive ? "⏸️" : "▶️"} {formatTime(timerDisplay)}
              </button>
            </div>
          </div>
        )}
      </div>

      <textarea
        value={notes}
        onChange={(e) => setNotes(e.target.value)}
        placeholder={isExecuting ? "Notes (optional)" : "e.g., negatives, RPE"}
        className="notes-input"
        rows="2"
      />

      <button
        onClick={() => onDelete(exerciseIndex, setIndex)}
        className="delete-set-btn"
      >
        🗑️ Delete Set
      </button>
    </div>
  );
}

export default SetLogger;