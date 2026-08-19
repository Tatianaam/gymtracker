import React, { useState, useContext } from "react";
import { db } from "../firebase.js";
import { collection, query, where, getDocs, addDoc } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import "../styles/TrainerMessageParser.css";

function TrainerMessageParser({ onParse, onClose }) {
    const { user } = useContext(AuthContext);
    const [text, setText] = useState("");
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [parsedExercises, setParsedExercises] = useState([]);

  const parseTrainerMessage = async () => {
  setError("");
  setLoading(true);

  try {
    // Get all exercises for fuzzy matching
    const sharedQuery = query(
      collection(db, "exercises"),
      where("userId", "==", null)
    );
    const customQuery = query(
      collection(db, "exercises"),
      where("userId", "==", user.uid)
    );

    const sharedSnapshot = await getDocs(sharedQuery);
    const customSnapshot = await getDocs(customQuery);

    const allExercises = [];
    sharedSnapshot.forEach((doc) => {
      allExercises.push({ id: doc.id, ...doc.data() });
    });
    customSnapshot.forEach((doc) => {
      allExercises.push({ id: doc.id, ...doc.data() });
    });

    // Parse the text
    const lines = text.split("\n").filter((line) => line.trim());
    const parsedExercises = [];
    const importErrors = [];

    for (const line of lines) {
      // Check if this is a "Сет:" line with multiple exercises
      if (line.includes("Сет:") && line.includes("+")) {
        // Split by "+" to get individual exercises
        const setContent = line.split("Сет:")[1]; // Get everything after "Сет:"
        const exerciseParts = setContent.split("+");

        for (const part of exerciseParts) {
          const trimmed = part.trim();
          // Match exercise name and reps: "тяга кантов к груди 4*15"
          const match = trimmed.match(/^(.+?)\s+(\d+\*[\d,]+.*)$/);

          if (match) {
            const exerciseName = match[1]
              .trim()
              .replace(/^[\.\-\s]+/, "");
            const repsInfo = match[2].trim();

            const foundExercise = findBestMatch(exerciseName, allExercises);

            if (foundExercise) {
              const sets = parseRepsInfo(repsInfo);
              parsedExercises.push({
                id: foundExercise.id,
                name: foundExercise.name,
                url: foundExercise.url || "",
                sets: sets,
              });
            } else {
              const sets = parseRepsInfo(repsInfo);
              importErrors.push({
                userId: user.uid,
                originalName: exerciseName,
                repsInfo: repsInfo,
                sets: sets,
                createdAt: new Date(),
                workoutDate: new Date().toISOString().split("T")[0],
              });

              parsedExercises.push({
                name: exerciseName,
                url: "",
                sets: sets,
                isUnmatched: true,
              });
            }
          }
        }
      } else {
        // Regular numbered line: "1. Exercise name reps"
        const match = line.match(/^[\d\-\.]\s*(.+?)\s+(\d+\*[\d,]+.*?)$/);

        if (match) {
          const exerciseName = match[1]
            .trim()
            .replace(/^[\.\-\s]+/, "");
          const repsInfo = match[2].trim();

          const foundExercise = findBestMatch(exerciseName, allExercises);

          if (foundExercise) {
            const sets = parseRepsInfo(repsInfo);
            parsedExercises.push({
              id: foundExercise.id,
              name: foundExercise.name,
              url: foundExercise.url || "",
              sets: sets,
            });
          } else {
            const sets = parseRepsInfo(repsInfo);
            importErrors.push({
              userId: user.uid,
              originalName: exerciseName,
              repsInfo: repsInfo,
              sets: sets,
              createdAt: new Date(),
              workoutDate: new Date().toISOString().split("T")[0],
            });

            parsedExercises.push({
              name: exerciseName,
              url: "",
              sets: sets,
              isUnmatched: true,
            });
          }
        }
      }
    }

    if (parsedExercises.length === 0) {
      setError("Could not parse any exercises. Check the format.");
      setLoading(false);
      return;
    }

    // Save import errors to database for troubleshooting
    if (importErrors.length > 0) {
      for (const error of importErrors) {
        await addDoc(collection(db, "import_errors"), error);
      }
    }

    console.log(
      `✅ Parsed ${parsedExercises.length} exercises, ${importErrors.length} unmatched`
    );

    onParse(parsedExercises);
  } catch (err) {
    console.error("Parse error:", err);
    setError("Error parsing message: " + err.message);
  } finally {
    setLoading(false);
  }
};

    const findBestMatch = (input, exercises) => {
        // Normalize input
        const normalized = input.toLowerCase().trim();

        // Try exact match first
        let match = exercises.find(
            (ex) => ex.name.toLowerCase() === normalized
        );
        if (match) return match;

        // Try partial match (contains)
        match = exercises.find((ex) =>
            ex.name.toLowerCase().includes(normalized)
        );
        if (match) return match;

        // Try if input is contained in exercise name
        match = exercises.find((ex) =>
            normalized.includes(ex.name.toLowerCase())
        );
        if (match) return match;

        return null;
    };

    const parseRepsInfo = (info) => {
        const sets = [];
        // Find all patterns like "1*12", "2*макс", "1 * 6 негативы"
        // Handles spaces around asterisk and modifiers like "негативы"
        const pattern = /(\d+)\s*\*\s*(\d+|макс)(?:\s+(\w+))?/g;
        let match;

        while ((match = pattern.exec(info)) !== null) {
            const count = parseInt(match[1]);
            const repsStr = match[2];
            const modifier = match[3]; // e.g., "негативы"

            let repsValue = 0;
            if (repsStr === "макс") {
                repsValue = 15;
            } else {
                repsValue = parseInt(repsStr);
            }

            const hasNegatives = modifier && modifier.toLowerCase().includes("негатив");

            for (let i = 0; i < count; i++) {
                sets.push({
                    weight: 0,
                    reps: repsValue,
                    duration: 0,
                    notes: hasNegatives ? "negatives" : "",
                });
            }
        }

        return sets.length > 0
            ? sets
            : [{ weight: 0, reps: 0, duration: 0, notes: "" }];
    };

    return (
        <div className="modal-overlay" onClick={onClose}>
            <div className="modal-content" onClick={(e) => e.stopPropagation()}>
                <div className="modal-header">
                    <h2>📋 Parse Trainer Message</h2>
                    <button onClick={onClose} className="close-btn">
                        ✕
                    </button>
                </div>

                <textarea
                    value={text}
                    onChange={(e) => setText(e.target.value)}
                    placeholder="Paste trainer's message here...&#10;&#10;Example:&#10;1. Подтягивания с резиной 1*12, без резинки 2*макс&#10;2. Жим гантелей сидя 4*15,12,12,12&#10;3. Тяга штанги к поясу 4*15,12,10,10"
                    className="trainer-textarea"
                    autoFocus
                />

                <div className="parser-actions">
                    <button
                        onClick={parseTrainerMessage}
                        disabled={loading || !text.trim()}
                        className="parse-btn"
                    >
                        {loading ? "Parsing..." : "✨ Parse & Add Exercises"}
                    </button>
                    <button onClick={onClose} className="cancel-btn">
                        Cancel
                    </button>
                </div>

                {error && <p className="error">{error}</p>}

                {/* Show results after parsing */}
                {parsedExercises && parsedExercises.length > 0 && !loading && (
                    <div className="parse-results">
                        <p className="success-msg">✅ Parsed {parsedExercises.length} exercises</p>
                        {parsedExercises.some((ex) => ex.isUnmatched) && (
                            <p className="warning-msg">
                                ⚠️ {parsedExercises.filter((ex) => ex.isUnmatched).length} exercises were not found in library (saved as custom)
                            </p>
                        )}
                    </div>
                )}

                <div className="format-guide">
                    <h4>📝 Format:</h4>
                    <pre>{`1. Exercise name 4*15,12,10,8
2. Another exercise 3*20
3. Exercise 1*макс, 2*8`}</pre>
                </div>

                {error && <p className="error">{error}</p>}

            </div>
        </div>
    );
}

export default TrainerMessageParser;