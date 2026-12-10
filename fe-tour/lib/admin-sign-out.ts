import { signOut } from "./auth";

export async function signOutAdmin(navigate: (path: string) => void) {
  try {
    await signOut();
  } catch {
    // signOut clears the local session even if the backend call fails.
  } finally {
    navigate("/");
  }
}
