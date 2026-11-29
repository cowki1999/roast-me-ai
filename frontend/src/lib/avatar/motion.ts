// Pure motion logic for the avatar: which VRM expressions to set at a moment.
// Kept free of three.js so it can be unit-tested.

export type MouthShape = "a" | "i" | "u" | "e" | "o" | "closed";
export type MouthCue = { shape: MouthShape; startMs: number; endMs: number };
export type Emotion =
  "smug" | "amused" | "unimpressed" | "impressed" | "defeated" | "calm";

/** VRM 1.0 preset names for the five vowels. */
export const visemes = ["aa", "ih", "ou", "ee", "oh"] as const;
export type Viseme = (typeof visemes)[number];
const vowel: Record<Exclude<MouthShape, "closed">, Viseme> = {
  a: "aa",
  i: "ih",
  u: "ou",
  e: "ee",
  o: "oh",
};

export type Weights = Partial<Record<string, number>>;

/** Blend into the next cue over this many ms so the mouth doesn't snap. */
export const BLEND_MS = 60;

function cueIndexAt(cues: MouthCue[], ms: number) {
  let lo = 0,
    hi = cues.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (ms < cues[mid].startMs) hi = mid - 1;
    else if (ms >= cues[mid].endMs) lo = mid + 1;
    else return mid;
  }
  return -1;
}

function shapeWeights(shape: MouthShape | undefined, amount: number): Weights {
  if (!shape || shape === "closed" || amount <= 0) return {};
  return { [vowel[shape]]: amount };
}

/**
 * Mouth weights at a playback position. Outside the cues the mouth is closed.
 * Near the end of a cue it cross-fades into the next one.
 */
export function mouthAt(cues: MouthCue[], ms: number, open = 1): Weights {
  const i = cueIndexAt(cues, ms);
  if (i < 0) return {};
  const cue = cues[i];
  const next = cues[i + 1];
  const left = cue.endMs - ms;
  const blend = next && left < BLEND_MS ? 1 - left / BLEND_MS : 0;
  const out: Weights = {};
  for (const [name, w] of Object.entries(
    shapeWeights(cue.shape, open * (1 - blend)),
  ))
    out[name] = (out[name] ?? 0) + (w ?? 0);
  for (const [name, w] of Object.entries(
    shapeWeights(next?.shape, open * blend),
  ))
    out[name] = (out[name] ?? 0) + (w ?? 0);
  return out;
}

/** Facial expression for the rival's mood, as VRM preset weights. */
export function expressionFor(emotion: Emotion | null | undefined): Weights {
  switch (emotion) {
    case "smug":
      return { relaxed: 0.45, happy: 0.2 };
    case "amused":
      return { happy: 0.55 };
    case "unimpressed":
      return { angry: 0.25, relaxed: 0.2 };
    case "impressed":
      return { surprised: 0.35, happy: 0.25 };
    case "defeated":
      return { sad: 0.35, happy: 0.2 };
    case "calm":
      return { relaxed: 0.25 };
    default:
      return {};
  }
}

/** Frame-rate independent approach to a target (exponential smoothing). */
export function approach(
  current: number,
  target: number,
  rate: number,
  dt: number,
) {
  return target + (current - target) * Math.exp(-rate * dt);
}

/** Every expression name either function can set, so stale ones get reset. */
export const controlled = [
  ...visemes,
  "happy",
  "angry",
  "sad",
  "relaxed",
  "surprised",
] as const;
