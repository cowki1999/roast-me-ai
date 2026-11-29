"use client";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { api } from "@/lib/api";
import type { Emotion, MouthCue } from "@/lib/avatar/motion";
import type { Stage } from "@/lib/avatar/stage";
import type { components } from "@/lib/schema";
import styles from "./preview.module.css";

type SampleSpeech = components["schemas"]["SampleSpeech"];

const emotions: [Emotion, string][] = [
  ["smug", "余裕"],
  ["amused", "面白がる"],
  ["unimpressed", "呆れ"],
  ["impressed", "感心"],
  ["defeated", "負けを認める"],
  ["calm", "穏当"],
];

/** Mouth-only demo when no voice engine is running: a, i, u, e, o, closed. */
function demoCues(): MouthCue[] {
  const shapes = ["a", "i", "u", "e", "o", "closed"] as const;
  return Array.from({ length: 24 }, (_, i) => ({
    shape: shapes[i % shapes.length],
    startMs: i * 150,
    endMs: (i + 1) * 150,
  }));
}

type Load = "loading" | "ready" | "missing" | "error";

export default function AvatarPreview() {
  const host = useRef<HTMLDivElement>(null);
  const stage = useRef<Stage | null>(null);
  const audio = useRef<HTMLAudioElement>(null);
  const demoTimer = useRef<number | null>(null);
  const [load, setLoad] = useState<Load>("loading");
  const [emotion, setEmotion] = useState<Emotion>("smug");
  const [speaking, setSpeaking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [sample, setSample] = useState<SampleSpeech | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    const target = host.current!;
    void import("@/lib/avatar/stage")
      .then(async ({ createStage, ModelMissingError }) => {
        try {
          const instance = await createStage(target, controller.signal);
          if (controller.signal.aborted) return instance.dispose();
          instance.setEmotion("smug");
          stage.current = instance;
          setLoad("ready");
        } catch (e) {
          if (controller.signal.aborted) return;
          setLoad(e instanceof ModelMissingError ? "missing" : "error");
        }
      })
      .catch(() => !controller.signal.aborted && setLoad("error"));
    const player = audio.current;
    return () => {
      controller.abort();
      player?.pause();
      if (demoTimer.current) clearTimeout(demoTimer.current);
      stage.current?.dispose();
      stage.current = null;
    };
  }, []);

  function stop() {
    audio.current?.pause();
    if (demoTimer.current) clearTimeout(demoTimer.current);
    demoTimer.current = null;
    stage.current?.silence();
    setSpeaking(false);
  }

  async function speak() {
    stop();
    setBusy(true);
    setMessage("");
    try {
      const speech = sample ?? (await api<SampleSpeech>("/voice/sample"));
      setSample(speech);
      const el = audio.current!;
      el.src = speech.audioUrl;
      stage.current?.speak(speech.mouth as MouthCue[], () =>
        el.paused || el.ended ? null : el.currentTime * 1000,
      );
      await el.play();
      setSpeaking(true);
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "声を再生できませんでした。");
    } finally {
      setBusy(false);
    }
  }

  function mouthOnly() {
    stop();
    const cues = demoCues();
    const start = performance.now();
    const end = cues[cues.length - 1].endMs;
    stage.current?.speak(cues, () => {
      const ms = performance.now() - start;
      return ms < end ? ms : null;
    });
    setSpeaking(true);
    demoTimer.current = window.setTimeout(stop, end);
  }

  function chooseEmotion(next: Emotion) {
    setEmotion(next);
    stage.current?.setEmotion(next);
  }

  const ready = load === "ready";
  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <Link href="/">← ROAST ME</Link>
        <span>AVATAR LAB / VRM</span>
      </header>
      <div className={styles.intro}>
        <p className={styles.eyebrow}>声と表情を、確かめる。</p>
        <h1>啓太に、会ってみる。</h1>
        <p>VRMモデルを、啓太の声・口の形・表情で動かします。</p>
      </div>
      <div className={styles.grid}>
        <section className={styles.stage} aria-label="アバター表示">
          <span className={styles.badge}>
            PREVIEW <i /> VRM
          </span>
          <div
            ref={host}
            className={styles.canvas}
            data-testid="avatar-stage"
          />
          {load === "loading" && (
            <div className={styles.loading}>モデルを読み込み中…</div>
          )}
          {load === "missing" && (
            <div className={styles.loading} role="status">
              VRMモデルがまだありません
              <span>
                VRoid Studioで書き出したファイルを assets/avatar/keita.vrm
                に置いて、再読み込みしてください。
              </span>
            </div>
          )}
          {load === "error" && (
            <div className={styles.loading} role="alert">
              モデルを表示できませんでした
              <span>VRMファイルとブラウザのWebGL対応を確認してください。</span>
            </div>
          )}
        </section>
        <section className={styles.panel} aria-label="操作">
          <p className={styles.eyebrow}>SAMPLE LINE</p>
          <blockquote>
            {sample?.text ??
              "「▶ 声で話す」を押すと、啓太の声で台詞を読み上げます。"}
          </blockquote>
          <p role="status" className={styles.status}>
            {speaking ? "啓太が話しています" : ready ? "話せます" : "準備中"}
          </p>
          {message && (
            <div role="alert" className={styles.error}>
              {message}
            </div>
          )}
          <div className={styles.controls}>
            <button
              className={styles.primary}
              disabled={!ready || busy}
              onClick={() => void speak()}
            >
              {busy ? "声を準備中…" : "▶ 声で話す"}
            </button>
            <button disabled={!speaking} onClick={stop}>
              停止
            </button>
          </div>
          <button
            className={styles.restart}
            disabled={!ready}
            onClick={mouthOnly}
          >
            口の形だけ試す（音なし）
          </button>
          <p className={styles.eyebrow}>表情</p>
          <div className="choices">
            {emotions.map(([value, label]) => (
              <button
                key={value}
                aria-pressed={emotion === value}
                disabled={!ready}
                onClick={() => chooseEmotion(value)}
              >
                {label}
              </button>
            ))}
          </div>
          <div className={styles.evaluate}>
            <h3>見て、聞いて、確かめてください。</h3>
            <p>
              口の形は声に合っているか。表情はライバルらしいか。
              <br />
              啓太に話しかけられている感覚はあるか。
            </p>
          </div>
          <audio
            ref={audio}
            preload="none"
            onEnded={stop}
            onPause={() => setSpeaking(false)}
          />
        </section>
      </div>
      <footer className={styles.footer}>
        <p>声: {sample?.creditText ?? "VOICEVOX（再生時に表示）"}</p>
        <p>モデル: assets/avatar/keita.vrm（VRoid Studioで作成）</p>
      </footer>
    </main>
  );
}
