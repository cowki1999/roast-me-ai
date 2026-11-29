import * as THREE from "three";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";
import { VRMLoaderPlugin, VRMUtils, type VRM } from "@pixiv/three-vrm";
import {
  approach,
  controlled,
  expressionFor,
  mouthAt,
  type Emotion,
  type MouthCue,
} from "./motion";
import { profile } from "./profile";

/** Current playback position in ms, or null when not speaking. */
export type Clock = () => number | null;

export type Stage = {
  /** Drive the mouth from cues against a clock (usually an audio element). */
  speak(cues: MouthCue[], clock: Clock): void;
  /** Close the mouth now (stop, pause, end). */
  silence(): void;
  setEmotion(emotion: Emotion | null): void;
  dispose(): void;
};

export class ModelMissingError extends Error {}

export async function createStage(
  host: HTMLElement,
  signal: AbortSignal,
): Promise<Stage> {
  const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 1.5));
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.domElement.setAttribute("role", "img");
  renderer.domElement.setAttribute("aria-label", "ライバルの3D表示");
  host.append(renderer.domElement);

  const scene = new THREE.Scene();
  const camera = new THREE.PerspectiveCamera(profile.camera.fov, 1, 0.01, 50);
  scene.add(new THREE.HemisphereLight(0xffffff, 0x8899aa, 1.6));
  const key = new THREE.DirectionalLight(0xffffff, 1.6);
  key.position.set(1, 2, 3);
  scene.add(key);

  const cleanup = () => {
    renderer.dispose();
    renderer.domElement.remove();
  };

  const loader = new GLTFLoader();
  loader.register((parser) => new VRMLoaderPlugin(parser));
  let vrm: VRM;
  try {
    const response = await fetch(profile.modelUrl, {
      signal,
      cache: "no-store",
    });
    if (response.status === 404) throw new ModelMissingError();
    if (!response.ok) throw new Error(`model ${response.status}`);
    const gltf = await loader.parseAsync(await response.arrayBuffer(), "");
    if (!gltf.userData.vrm) throw new Error("not a VRM file");
    vrm = gltf.userData.vrm as VRM;
  } catch (e) {
    cleanup();
    throw e;
  }
  VRMUtils.removeUnnecessaryVertices(vrm.scene);
  VRMUtils.combineSkeletons(vrm.scene);
  VRMUtils.rotateVRM0(vrm);
  scene.add(vrm.scene);

  const bone = (
    name: Parameters<NonNullable<VRM["humanoid"]>["getNormalizedBoneNode"]>[0],
  ) => vrm.humanoid?.getNormalizedBoneNode(name) ?? null;
  bone("leftUpperArm")?.rotation.set(0, 0, -profile.armDown);
  bone("rightUpperArm")?.rotation.set(0, 0, profile.armDown);
  vrm.update(0);

  // Chest-up framing from the head bone, so any VRoid height works.
  const head = bone("head");
  const headPos = new THREE.Vector3();
  (head ?? vrm.scene).getWorldPosition(headPos);
  camera.position.set(
    0,
    headPos.y + profile.camera.height,
    profile.camera.distance,
  );
  camera.lookAt(0, headPos.y - profile.camera.aimDrop, 0);
  if (vrm.lookAt) vrm.lookAt.target = camera;

  const resize = () => {
    const { clientWidth: w, clientHeight: h } = host;
    if (!w || !h) return;
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
  };
  const observer = new ResizeObserver(resize);
  observer.observe(host);
  resize();

  const reduced = matchMedia("(prefers-reduced-motion: reduce)");
  const weights = new Map<string, number>(controlled.map((n) => [n, 0]));
  let cues: MouthCue[] = [];
  let clock: Clock = () => null;
  let emotion: Emotion | null = null;
  let nextBlink = profile.blinkEvery;
  let blinkStart = -1;
  let frame = 0;
  let disposed = false;
  const timer = new THREE.Timer();

  const tick = (now: number) => {
    if (disposed) return;
    frame = requestAnimationFrame(tick);
    timer.update(now);
    const dt = Math.min(timer.getDelta(), 0.1);
    const t = timer.getElapsed();

    const ms = clock();
    const mouth = ms === null ? {} : mouthAt(cues, ms, profile.mouthOpen);
    const face = expressionFor(emotion);
    let open = 0;
    for (const name of controlled) {
      const target =
        (mouth[name] ?? 0) + (face[name] ?? 0) * profile.expressionScale;
      // Vowels (two-letter presets) move fast; moods drift in slowly.
      const vowel = name.length === 2;
      const value = approach(weights.get(name)!, target, vowel ? 28 : 4, dt);
      weights.set(name, value);
      vrm.expressionManager?.setValue(name, value);
      if (vowel) open += value;
    }

    if (!reduced.matches) {
      if (blinkStart < 0 && t > nextBlink) blinkStart = t;
      const phase = blinkStart < 0 ? 0 : (t - blinkStart) / 0.15;
      vrm.expressionManager?.setValue(
        "blink",
        phase > 0 && phase < 1 ? Math.sin(phase * Math.PI) : 0,
      );
      if (phase >= 1) {
        blinkStart = -1;
        nextBlink = t + profile.blinkEvery * (0.6 + Math.random() * 0.8);
      }
      if (head) {
        head.rotation.y = Math.sin(t * 0.6) * 0.04;
        head.rotation.x =
          Math.sin(t * 0.43) * 0.02 +
          (ms !== null ? Math.sin(t * 7) * 0.008 : 0);
      }
    } else {
      vrm.expressionManager?.setValue("blink", 0);
    }

    vrm.update(dt);
    renderer.render(scene, camera);
    host.dataset.mouth = open.toFixed(3);
    host.dataset.emotion = emotion ?? "";
  };
  frame = requestAnimationFrame(tick);
  host.dataset.ready = "true";

  return {
    speak(next, nextClock) {
      cues = next;
      clock = nextClock;
    },
    silence() {
      cues = [];
      clock = () => null;
      // Close at once rather than easing, so a stop looks like a stop.
      for (const name of ["aa", "ih", "ou", "ee", "oh"]) {
        weights.set(name, 0);
        vrm.expressionManager?.setValue(name, 0);
      }
      host.dataset.mouth = "0.000";
    },
    setEmotion(next) {
      emotion = next;
    },
    dispose() {
      disposed = true;
      cancelAnimationFrame(frame);
      observer.disconnect();
      scene.remove(vrm.scene);
      VRMUtils.deepDispose(vrm.scene);
      cleanup();
      delete host.dataset.ready;
    },
  };
}
