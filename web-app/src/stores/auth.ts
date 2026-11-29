import { defineStore } from "pinia";

/**
 * User roles supported by the system.
 */
export type UserRole = "DOCTOR" | "PATIENT";

/**
 * Pinia authentication store managing user role, actor ID, and display name.
 */
export const useAuthStore = defineStore("auth", {
  state: () => ({
    role: null as UserRole | null,
    actorId: "",
    displayName: "",
  }),
  getters: {
    /**
     * True if the user has an assigned role and non-empty actor ID.
     */
    isAuthenticated: (s): boolean => s.role !== null && s.actorId.length > 0,
  },
  actions: {
    /**
     * Log in as a clinical doctor.
     */
    loginAsDoctor(doctorId: string, name = "主治医师") {
      this.role = "DOCTOR";
      this.actorId = doctorId;
      this.displayName = name;
    },
    /**
     * Log in as a patient.
     */
    loginAsPatient(patientId: string, name = "随访患者") {
      this.role = "PATIENT";
      this.actorId = patientId;
      this.displayName = name;
    },
    /**
     * Log out and reset authentication state.
     */
    logout() {
      this.role = null;
      this.actorId = "";
      this.displayName = "";
    },
  },
});
