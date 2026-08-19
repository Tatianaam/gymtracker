import React, { useState, useContext } from "react";
import { db, auth } from "../firebase.js";
import { doc, setDoc } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import "../styles/ProfileSetup.css";

function ProfileSetup() {
  const { user } = useContext(AuthContext);
  const [height, setHeight] = useState("");
  const [weight, setWeight] = useState("");
  const [age, setAge] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const handleSubmit = async (e) => {
    e.preventDefault();
    console.log("Form submitted"); // Debug log
    
    setError("");
    setLoading(true);

    if (!height || !weight || !age) {
      setError("Please fill in all fields");
      setLoading(false);
      return;
    }

    if (!user) {
      setError("User not logged in");
      setLoading(false);
      return;
    }

    try {
      console.log("Saving user:", user.uid); // Debug log
      
      await setDoc(doc(db, "users", user.uid), {
        email: user.email,
        height: parseInt(height),
        weight: parseInt(weight),
        age: parseInt(age),
        createdAt: new Date(),
        fitnessAppIntegrations: {},
      });
      
      console.log("Profile saved successfully!"); // Debug log
    } catch (err) {
      console.error("Error saving profile:", err); // Debug log
      setError("Failed to save profile: " + err.message);
      setLoading(false);
    }
  };

  return (
    <div className="profile-setup-container">
      <div className="profile-setup-card">
        <h1>💪 Complete Your Profile</h1>
        <p>Help us get to know you better</p>

        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label>Height (cm)</label>
            <input
              type="number"
              placeholder="e.g., 180"
              value={height}
              onChange={(e) => setHeight(e.target.value)}
              required
            />
          </div>

          <div className="form-group">
            <label>Weight (kg)</label>
            <input
              type="number"
              placeholder="e.g., 85"
              value={weight}
              onChange={(e) => setWeight(e.target.value)}
              required
            />
          </div>

          <div className="form-group">
            <label>Age</label>
            <input
              type="number"
              placeholder="e.g., 28"
              value={age}
              onChange={(e) => setAge(e.target.value)}
              required
            />
          </div>

          <button type="submit" disabled={loading}>
            {loading ? "Saving..." : "Complete Profile"}
          </button>
        </form>

        {error && <p className="error">{error}</p>}
      </div>
    </div>
  );
}

export default ProfileSetup;