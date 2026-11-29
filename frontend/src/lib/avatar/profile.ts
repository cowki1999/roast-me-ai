// Model-specific settings. Swapping the VRM (e.g. a new VRoid export) should
// only need changes here, never in the stage or the screens.
export const profile = {
  /** Served by /api/avatar/model from AVATAR_MODEL_PATH (default assets/avatar/keita.vrm). */
  modelUrl: "/api/avatar/model",
  /** VRoid exports stand in a T-pose; rotate the upper arms down (radians). */
  armDown: 1.2,
  /** Chest-up framing relative to the head bone (metres). */
  camera: { distance: 0.85, height: -0.05, aimDrop: 0.1, fov: 28 },
  /** Scale for vowel shapes; VRoid mouths look natural a little under 1. */
  mouthOpen: 0.85,
  /** Scale for emotion expressions on this model. */
  expressionScale: 1,
  /** Seconds between blinks, on average. */
  blinkEvery: 4.2,
} as const;
