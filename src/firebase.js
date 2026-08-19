import { initializeApp } from "firebase/app";
import { getAuth } from "firebase/auth";
import { getFirestore } from "firebase/firestore";

const firebaseConfig = {
  apiKey: "AIzaSyDMti4V1aQVBZl2NWeaGdWhZZEuzOfTlVU",
  authDomain: "gym-tracker-50208.firebaseapp.com",
  projectId: "gym-tracker-50208",
  storageBucket: "gym-tracker-50208.firebasestorage.app",
  messagingSenderId: "1089053078241",
  appId: "1:1089053078241:web:49e471f91281fed2fa7da0",
  measurementId: "G-XWHSP9DZ2P"
};

const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const db = getFirestore(app);