import { createContext, useContext, useEffect, useState } from 'react';
import { getRunResults } from '../api/client.js';
export const PlatformContext = createContext(null);
export const useApp = () => useContext(PlatformContext);

// Keep a prior run's comparison separate from the active report during navigation.
export function useRunResults(run) {
  const [loaded, set] = useState(null);
  const id = run?.runId;
  useEffect(() => {
    if (!id) return;
    let live = true;
    getRunResults(id)
      .then((rows) => {
        if (live) set({ id, rows });
      })
      .catch((e) => {
        if (live) set({ id, error: e.message });
      });
    return () => {
      live = false;
    };
  }, [id, run?.status, run?.completed]);
  return loaded?.id === id ? loaded : null;
}
