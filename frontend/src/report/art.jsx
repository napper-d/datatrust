import { Database } from 'lucide-react';
export function Logo() {
  return (
    <svg width="34" height="36" viewBox="0 0 36 38" fill="none" aria-hidden="true">
      <path d="M2 10 17.8 1 34 10 18 19z" fill="currentColor" opacity=".73" />
      <path d="M2 14.5 16 22.4V37L2 29Z" fill="currentColor" />
      <path d="m34 14.5-14 8V37l14-8Z" fill="currentColor" opacity=".86" />
      <path
        d="m11.2 9 5.1 3 8-4.8"
        stroke="var(--card)"
        strokeWidth="2.7"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}
export function DatabaseIcon({ e }) {
  if (!['postgres', 'hive', 'neo4j'].includes(e))
    return (
      <span className="db-icon">
        <Database size={20} />
      </span>
    );
  return (
    <span className={'db-icon ' + e}>
      {e === 'postgres' ? (
        <svg
          width="25"
          height="25"
          viewBox="0 0 30 30"
          stroke="currentColor"
          strokeWidth="1.55"
          strokeLinecap="round"
          strokeLinejoin="round"
          fill="none"
        >
          <path d="M14 5C2.4.7.2 7.8 5.6 20.6c1.4 3.4 3.4 1.5 5.4-1.3m5-14c10.3-5.2 15.8.6 8 13.7l-2.2-2.4m-8.4 4c-3 1.5-6-1.2-3.8-9.5C11.5 3 21 3.6 23.1 10.3c-3.8-.8-2.9 3.1-2.7 5.2 0 1.2-.5 2.8-1.7 3.7" />
          <path d="M10 12c2-1 4.2-1.7 4.4 1 .3 3-1.4 6.2-1.1 8.8l.5 3c.5 3.7 5 3 5.2-.6l.2-4.7c5.7 4.2 12-1.6 6.8-.3-2.5.6-3.5-.4-5.2-2.5M13 20c-1.8 4.9-6.1 2-5.7 3.8.4 1.5 3.7 2.2 6.2.1" />
          <path d="m12 13 .4.1m9.4-1.2.4-.1" strokeWidth="2" />
        </svg>
      ) : e === 'hive' ? (
        <svg
          width="24"
          height="24"
          viewBox="0 0 30 30"
          fill="none"
          stroke="currentColor"
          strokeWidth="2.15"
          strokeLinejoin="round"
        >
          <path d="m15 2 6 3.6v7L15 16l-6-3.4v-7zm-6 10.5-6 3.6v7l6 3.5 6-3.5V16m6-3.5 6 3.6v7l-6 3.5-6-3.5" />
        </svg>
      ) : (
        <svg width="26" height="26" viewBox="0 0 28 28" fill="none" stroke="currentColor" strokeWidth="2">
          <path d="m10 16 6-6m-3 10h7m.5-15 4-2" />
          <circle cx="8" cy="19" r="5" />
          <circle cx="18" cy="7" r="4" />
          <circle cx="22" cy="20" r="3" />
        </svg>
      )}
    </span>
  );
}
export function Terrain() {
  return (
    <svg className="terrain" viewBox="0 0 820 270" preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <linearGradient id="mist">
          <stop stopColor="#95ffd1" stopOpacity="0" />
          <stop offset=".62" stopColor="#a0ffd6" stopOpacity=".77" />
          <stop offset="1" stopColor="#c0ff94" stopOpacity=".23" />
        </linearGradient>
      </defs>
      {Array.from({ length: 74 }, (_, i) => (
        <path
          key={i}
          d={`M-40 ${210 + i * 1.4} Q135 ${90 + i * 4} 280 ${166 + i * 1.94} T545 ${132 + i * 0.7} T865 ${88 + i * 3.5}`}
          stroke="url(#mist)"
          strokeWidth=".8"
          opacity={0.92 - i / 110}
          fill="none"
        />
      ))}
      {Array.from({ length: 48 }, (_, i) => (
        <path
          key={i}
          d={`M-10 ${80 + i * 3} Q310 ${360 - i} 500 ${167 + i} T865 ${33 + i * 5}`}
          stroke="url(#mist)"
          strokeWidth=".75"
          opacity=".4"
          fill="none"
        />
      ))}
    </svg>
  );
}
