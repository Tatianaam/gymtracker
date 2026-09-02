import React, { useState, useEffect } from "react";
import "../styles/SetLogger.css";

function SetLogger({
  set,
  setIndex,
  exerciseIndex,
  onUpdate,
  onDelete,
  onFinishSet,
  isExecuting = false,
  isCurrentSet = true,
  setId,
  startTimer = false,
  isWorkoutComplete = false,
  lastExecutionSets = [],
  loadingLastExecution = false,
}) {
  const [weight, setWeight] = useState(set.weight || 0);
  const [reps, setReps] = useState(set.reps || 0);
  const [duration, setDuration] = useState(set.duration || 0);
  const [notes, setNotes] = useState(set.notes || "");
  const [timerActive, setTimerActive] = useState(false);
  const [timerDisplay, setTimerDisplay] = useState(duration);

  useEffect(() => {
    if (isWorkoutComplete) {
      setTimerActive(false);
      setTimerDisplay(duration);
      return;
    }

    if (startTimer) setTimerActive(true);
  }, [startTimer, isWorkoutComplete, duration]);

  useEffect(() => {
    let interval;
    if (timerActive && !isWorkoutComplete) {
      interval = setInterval(() => {
        setDuration((prev) => {
          const newDuration = prev + 1;
          setTimerDisplay(newDuration);
          return newDuration;
        });
      }, 1000);
    }
    return () => clearInterval(interval);
  }, [timerActive, isWorkoutComplete]);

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

  const previousExecutions = Array.isArray(lastExecutionSets)
    ? lastExecutionSets.map((group, groupIndex) => ({
        ...group,
        label: group?.label || (groupIndex === 0 ? "Latest workout" : "Previous workout"),
        sets: Array.isArray(group?.sets) ? group.sets : [],
      }))
    : [];

  return (
    <div id={setId} className={`set-logger ${isCurrentSet ? "active-set" : ""}`}>
      <div className="set-number">Set {setIndex + 1}</div>

      <div className={`set-inputs ${isExecuting ? "executing-inputs" : ""}`}>
        <div className="input-group">
          <label>Weight (lbs)</label>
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
          <>
            <div className="input-group">
              <label>Duration (s)</label>
              <input
                type="number"
                value={duration}
                onChange={(e) => setDuration(Number(e.target.value))}
                placeholder="0"
              />
            </div>
            {!isWorkoutComplete && (
              <div className="input-group">
                <label>Timer</label>
                <button
                  onClick={() => setTimerActive(!timerActive)}
                  className={`timer-btn ${timerActive ? "active" : ""}`}
                >
                  {timerActive ? "⏸️" : "▶️"} {formatTime(timerDisplay)}
                </button>
              </div>
            )}
          </>
        )}
      </div>

      <textarea
        value={notes}
        onChange={(e) => setNotes(e.target.value)}
        placeholder={isExecuting ? "Notes (optional)" : "e.g., negatives, RPE"}
        className="notes-input"
        rows="2"
      />

      <div className="last-execution-set" aria-label="Last executions for this set">
        {loadingLastExecution ? (
          <span className="last-execution-value">Loading...</span>
        ) : previousExecutions.length ? (
          previousExecutions.map((executionGroup, executionGroupIndex) => (
            <div className="last-execution-group" key={`${executionGroup.label}-${executionGroupIndex}`}>
              <span className="last-execution-label">{executionGroup.label}</span>
              <span className="last-execution-values">
                {executionGroup.sets.map((previousSet, previousSetIndex) => (
                  <span className="last-execution-value" key={`${executionGroupIndex}-${previousSetIndex}`}>
                    {previousSet.reps ?? "-"} - {previousSet.weight ?? "-"}
                  </span>
                ))}
              </span>
            </div>
          ))
        ) : (
          <span className="last-execution-empty">No previous set</span>
        )}
      </div>

      <div className="set-actions">
        <button
          onClick={() => onDelete(exerciseIndex, setIndex)}
          className="delete-set-btn"
        >
          🗑️ Delete Set
        </button>
        {onFinishSet && (
          <button
            onClick={() => {
              setTimerActive(false);
              onFinishSet(setIndex);
            }}
            className="finish-set-btn"
            disabled={!isCurrentSet}
          >
            {isCurrentSet ? "✓ Finish Set" : "Finished"}
          </button>
        )}
      </div>
    </div>
  );
}

export default SetLogger;