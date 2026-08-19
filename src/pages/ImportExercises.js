import React, { useState, useContext } from "react";
import { db } from "../firebase.js";
import { collection, addDoc } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import { useNavigate } from "react-router-dom";
import "../styles/ImportExercises.css";

function ImportExercises() {
  const { user } = useContext(AuthContext);
  const navigate = useNavigate();
  const [textInput, setTextInput] = useState("");
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  // Check if user is admin
  const isAdmin = user?.email === "tatiana28am@gmail.com";

  if (!isAdmin) {
    return (
      <div className="import-container">
        <div className="import-card">
          <h1>❌ Access Denied</h1>
          <p>Only admins can import exercises.</p>
          <button 
            onClick={() => navigate("/")}
            style={{
              padding: "10px 20px",
              background: "#667eea",
              color: "white",
              border: "none",
              borderRadius: "5px",
              cursor: "pointer",
              marginTop: "20px"
            }}
          >
            Back to Dashboard
          </button>
        </div>
      </div>
    );
  }

const parseExercises = (text) => {
  const lines = text.split("\n");
  const exercises = [];
  let currentExercise = null;
  let currentUrl = null;

  lines.forEach((line) => {
    line = line.trim();

    if (!line) return;

    // Check if line starts with a URL
    if (line.startsWith("http")) {
      currentUrl = line;
    }
    // Check if line is a dash (new exercise starting)
    else if (line.startsWith("-") || line.startsWith("–")) {
      // SAVE previous exercise if it's complete
      if (currentExercise && currentUrl) {
        exercises.push({
          name: currentExercise,
          url: currentUrl,
        });
      }
      // START new exercise
      const name = line.replace(/^[-–]\s*/, "").trim();
      if (name) {
        currentExercise = name;
        currentUrl = null; // Reset URL
      }
    }
  });

  // Don't forget the last one
  if (currentExercise && currentUrl) {
    exercises.push({
      name: currentExercise,
      url: currentUrl,
    });
  }

  return exercises;
};

  const handleImport = async () => {
    setError("");
    setMessage("");
    setLoading(true);

    try {
      const exercises = parseExercises(textInput);

      if (exercises.length === 0) {
        setError("No exercises found. Check your format.");
        setLoading(false);
        return;
      }

      console.log("Parsed exercises:", exercises);

      let successCount = 0;
      for (const exercise of exercises) {
        await addDoc(collection(db, "exercises"), {
          name: exercise.name,
          url: exercise.url,
          userId: user.uid,
          isCustom: true,
          createdAt: new Date(),
        });
        successCount++;
      }

      setMessage(`✅ Successfully imported ${successCount} exercises!`);
      setTextInput("");
    } catch (err) {
      console.error("Import error:", err);
      setError("Error importing exercises: " + err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="import-container">
      <div className="import-card">
        <h1>📋 Import Exercises from Telegram</h1>
        <p>Paste your exercise list below and we'll import them</p>

        <textarea
          value={textInput}
          onChange={(e) => setTextInput(e.target.value)}
          placeholder="Paste your Telegram exercises here..."
          rows="15"
          className="import-textarea"
        />

        <div className="import-actions">
          <button
            onClick={handleImport}
            disabled={loading || !textInput.trim()}
            className="import-btn"
          >
            {loading ? "Importing..." : "Import Exercises"}
          </button>
          <button
            onClick={() => navigate("/")}
            className="import-btn cancel-btn"
          >
            Back
          </button>
        </div>

        {message && <p className="success">{message}</p>}
        {error && <p className="error">{error}</p>}

        <div className="format-guide">
          <h3>Format:</h3>
          <pre>{`- Exercise Name
https://t.me/c/channel/123

- Another Exercise
https://t.me/c/channel/124`}</pre>
        </div>
      </div>
    </div>
  );
}

export default ImportExercises;