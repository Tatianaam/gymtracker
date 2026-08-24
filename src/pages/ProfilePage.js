import React, { useContext, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { doc, setDoc } from "firebase/firestore";
import { AuthContext } from "../AuthContext.js";
import { db } from "../firebase.js";
import "../styles/ProfileSetup.css";

function ProfilePage() {
  const { user, userProfile } = useContext(AuthContext);
  const navigate = useNavigate();
  const [height, setHeight] = useState("");
  const [weight, setWeight] = useState("");
  const [age, setAge] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    setHeight(userProfile?.height ?? "");
    setWeight(userProfile?.weight ?? "");
    setAge(userProfile?.age ?? "");
  }, [userProfile]);

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError("");
    setSaved(false);

    if (!user || !height || !weight || !age) {
      setError("Please fill in all fields");
      return;
    }

    setSaving(true);
    try {
      await setDoc(
        doc(db, "users", user.uid),
        {
          height: parseInt(height, 10),
          weight: parseInt(weight, 10),
          age: parseInt(age, 10),
        },
        { merge: true }
      );
      setSaved(true);
    } catch (saveError) {
      setError("Failed to save profile: " + saveError.message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="profile-setup-container">
      <div className="profile-setup-card">
        <button type="button" onClick={() => navigate("/")}>← Back</button>
        <h1>👤 Your Profile</h1>
        <p>{user?.email}</p>

        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label htmlFor="profile-height">Height (cm)</label>
            <input
              id="profile-height"
              type="number"
              value={height}
              onChange={(event) => setHeight(event.target.value)}
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="profile-weight">Weight (kg)</label>
            <input
              id="profile-weight"
              type="number"
              value={weight}
              onChange={(event) => setWeight(event.target.value)}
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="profile-age">Age</label>
            <input
              id="profile-age"
              type="number"
              value={age}
              onChange={(event) => setAge(event.target.value)}
              required
            />
          </div>

          <button type="submit" disabled={saving}>
            {saving ? "Saving..." : "Save Changes"}
          </button>
        </form>

        {saved && <p>Profile saved.</p>}
        {error && <p className="error">{error}</p>}
      </div>
    </div>
  );
}

export default ProfilePage;