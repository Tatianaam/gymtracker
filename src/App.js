import React, { useContext } from "react";
import { BrowserRouter, Routes, Route, Navigate } from "react-router-dom";
import { AuthProvider, AuthContext } from "./AuthContext.js";
import LoginPage from "./pages/LoginPage.js";
import ProfileSetup from "./pages/ProfileSetup.js";
import ProfilePage from "./pages/ProfilePage.js";
import Dashboard from "./pages/Dashboard.js";
import ImportExercises from "./pages/ImportExercises.js";
import WorkoutPage from "./pages/WorkoutPage.js";
import CurrentWorkoutPage from "./pages/CurrentWorkoutPage.js";
import "./App.css";

function AppContent() {
  const { user, userProfile, loading } = useContext(AuthContext);

  if (loading) {
    return <div className="loading">Loading...</div>;
  }

  if (!user) {
    return <LoginPage />;
  }

  if (!userProfile) {
    return <ProfileSetup />;
  }

  return (
    <Routes>
      <Route path="/" element={<Dashboard />} />
      <Route path="/profile" element={<ProfilePage />} />
      <Route path="/import" element={<ImportExercises />} />
      <Route path="/workout/:workoutId/current" element={<CurrentWorkoutPage />} />
      <Route path="/workout" element={<WorkoutPage />} />
      <Route path="/workout/:workoutId" element={<WorkoutPage />} />
    </Routes>
  );
}

function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppContent />
      </AuthProvider>
    </BrowserRouter>
  );
}

export default App;