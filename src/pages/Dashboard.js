import React, { useContext } from "react";
import { auth } from "../firebase.js";
import { signOut } from "firebase/auth";
import { AuthContext } from "../AuthContext.js";
import { useNavigate } from "react-router-dom";

function Dashboard() {
  const { user } = useContext(AuthContext);
  const navigate = useNavigate();

  const isAdmin = user?.email === "tatiana28am@gmail.com";

  const handleLogout = async () => {
    await signOut(auth);
  };

  return (
    <div className="dashboard">
      <nav className="navbar">
        <h1>💪 Gym Tracker</h1>
        <div>
          <p>Welcome, {user?.email}</p>
          {isAdmin && <span className="admin-badge">👑 Admin</span>}
          <button onClick={handleLogout}>Logout</button>
        </div>
      </nav>

      <div className="content">
        <h2>Dashboard</h2>
        <p>Start logging your workouts!</p>
        
        <div className="quick-actions">
          <button onClick={() => navigate("/workout")}>➕ New Workout</button>
          <button>👤 Profile</button>
          <button>💪 Exercises</button>
          {isAdmin && (
            <button onClick={() => navigate("/import")}>📋 Import from Telegram</button>
          )}
        </div>
      </div>
    </div>
  );
}

export default Dashboard;