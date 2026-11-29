import { describe, expect, it } from "vitest";
import {
  approach,
  BLEND_MS,
  controlled,
  expressionFor,
  mouthAt,
  type MouthCue,
} from "./motion";

const cues: MouthCue[] = [
  { shape: "closed", startMs: 0, endMs: 100 },
  { shape: "a", startMs: 100, endMs: 300 },
  { shape: "i", startMs: 300, endMs: 500 },
  { shape: "closed", startMs: 500, endMs: 600 },
];

describe("lip sync", () => {
  it("is closed outside speech and on closed cues", () => {
    expect(mouthAt(cues, -10)).toEqual({});
    expect(mouthAt(cues, 20)).toEqual({});
    expect(mouthAt(cues, 600)).toEqual({});
    expect(mouthAt([], 100)).toEqual({});
  });

  it("opens the vowel of the current cue", () => {
    expect(mouthAt(cues, 150)).toEqual({ aa: 1 });
    expect(mouthAt(cues, 350, 0.6)).toEqual({ ih: 0.6 });
  });

  it("cross-fades into the next cue just before the boundary", () => {
    const w = mouthAt(cues, 300 - BLEND_MS / 2);
    expect(w.aa).toBeCloseTo(0.5);
    expect(w.ih).toBeCloseTo(0.5);
    // Out of a closed cue the next vowel starts opening early.
    expect(mouthAt(cues, 100 - BLEND_MS / 2).aa).toBeCloseTo(0.5);
    // Into a closed cue the vowel just fades out.
    expect(mouthAt(cues, 500 - BLEND_MS / 4).ih).toBeCloseTo(0.25);
  });

  it("only sets names it also resets", () => {
    for (const ms of [120, 290, 450])
      for (const name of Object.keys(mouthAt(cues, ms)))
        expect(controlled).toContain(name);
  });
});

describe("expressions", () => {
  it("maps every rival emotion to known presets, and nothing for unknown", () => {
    for (const e of [
      "smug",
      "amused",
      "unimpressed",
      "impressed",
      "defeated",
      "calm",
    ] as const) {
      const w = expressionFor(e);
      expect(Object.keys(w).length).toBeGreaterThan(0);
      for (const [name, value] of Object.entries(w)) {
        expect(controlled).toContain(name);
        expect(value).toBeGreaterThan(0);
        expect(value).toBeLessThanOrEqual(0.6);
      }
    }
    expect(expressionFor(null)).toEqual({});
  });

  it("smooths toward a target regardless of frame rate", () => {
    const oneStep = approach(0, 1, 10, 0.1);
    let twoSteps = approach(0, 1, 10, 0.05);
    twoSteps = approach(twoSteps, 1, 10, 0.05);
    expect(oneStep).toBeCloseTo(twoSteps);
    expect(approach(0.3, 0.3, 10, 1)).toBe(0.3);
  });
});
