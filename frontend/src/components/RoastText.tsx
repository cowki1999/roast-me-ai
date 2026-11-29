"use client";
import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { useApp } from "@/components/AppShell";
import { api } from "@/lib/api";
import { stopAllMedia } from "@/lib/media";
import type { Roast, Speech } from "@/lib/types";

/** The rival's line; re-checks visibility on focus so suppression shows through. */
export default function RoastText({ initial }: { initial: Roast }) {
  const { me } = useApp();
  const query = useQuery({
    queryKey: ["roast", initial.id],
    queryFn: ({ signal }) => api<Roast>(`/roasts/${initial.id}`, { signal }),
    initialData: initial,
    refetchOnWindowFocus: true,
  });
  if (query.data.visibility === "SUPPRESSED") return null;
  return (
    <div className="roast-line">
      <p className="quote" role="status">
        {query.data.text}
      </p>
      {me?.speech.enabled && !me.paused && <SpeakButton roastId={initial.id} />}
    </div>
  );
}

function SpeakButton({ roastId }: { roastId: string }) {
  const audio = useRef<HTMLAudioElement>(null);
  const [state, setState] = useState<"idle" | "loading" | "playing">("idle");
  const [error, setError] = useState("");

  async function play() {
    setError("");
    setState("loading");
    try {
      // First playback synthesizes on the server; later ones are served from disk.
      const speech = await api<Speech>(`/roasts/${roastId}/speech`);
      stopAllMedia();
      const el = audio.current!;
      el.src = speech.audioUrl;
      await el.play();
      setState("playing");
    } catch (e) {
      setState("idle");
      setError(e instanceof Error ? e.message : "再生できませんでした。");
    }
  }

  function stop() {
    audio.current?.pause();
    setState("idle");
  }

  return (
    <div className="speak">
      <audio
        ref={audio}
        preload="none"
        onEnded={() => setState("idle")}
        onPause={() => setState("idle")}
      />
      {state === "playing" ? (
        <button type="button" className="quiet" onClick={stop}>
          ■ 止める
        </button>
      ) : (
        <button
          type="button"
          className="quiet"
          disabled={state === "loading"}
          onClick={() => void play()}
        >
          {state === "loading" ? "声を準備中…" : "▶ 声で聞く"}
        </button>
      )}
      {error && (
        <small role="alert" className="muted">
          {error}
        </small>
      )}
    </div>
  );
}
