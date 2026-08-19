import React, { useState, useEffect, useContext } from "react";
import { db } from "../firebase.js";
import { collection, query, where, getDocs } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import "../styles/ExercisePicker.css";

function ExercisePicker({ onSelect, onClose }) {
  const { user } = useContext(AuthContext);
  const [exercises, setExercises] = useState([]);
  const [filteredExercises, setFilteredExercises] = useState([]);
  const [search, setSearch] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    loadExercises();
  }, [user.uid]);

  useEffect(() => {
    if (search.trim() === "") {
      setFilteredExercises(exercises);
    } else {
      const filtered = exercises.filter((ex) =>
        ex.name.toLowerCase().includes(search.toLowerCase())
      );
      setFilteredExercises(filtered);
    }
  }, [search, exercises]);

  const loadExercises = async () => {
    try {
      // Get shared exercises
      const sharedQuery = query(
        collection(db, "exercises"),
        where("userId", "==", null)
      );
      const sharedSnapshot = await getDocs(sharedQuery);

      // Get user's custom exercises
      const customQuery = query(
        collection(db, "exercises"),
        where("userId", "==", user.uid)
      );
      const customSnapshot = await getDocs(customQuery);

      const allExercises = [];
      sharedSnapshot.forEach((doc) => {
        allExercises.push({ id: doc.id, ...doc.data() });
      });
      customSnapshot.forEach((doc) => {
        allExercises.push({ id: doc.id, ...doc.data() });
      });

      // Sort by name
      allExercises.sort((a, b) => a.name.localeCompare(b.name));

      setExercises(allExercises);
      setFilteredExercises(allExercises);
    } catch (error) {
      console.error("Error loading exercises:", error);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2>Select Exercise</h2>
          <button onClick={onClose} className="close-btn">
            ✕
          </button>
        </div>

        <input
          type="text"
          placeholder="Search exercises..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="search-input"
          autoFocus
        />

        <div className="exercises-grid">
          {loading ? (
            <p>Loading exercises...</p>
          ) : filteredExercises.length === 0 ? (
            <p>No exercises found</p>
          ) : (
            filteredExercises.map((exercise) => (
              <button
                key={exercise.id}
                onClick={() => onSelect(exercise)}
                className="exercise-option"
              >
                <div className="exercise-name">{exercise.name}</div>
                {exercise.isCustom && (
                  <span className="custom-badge">Custom</span>
                )}
              </button>
            ))
          )}
        </div>
      </div>
    </div>
  );
}

export default ExercisePicker;