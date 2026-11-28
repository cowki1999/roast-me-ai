"use client";
import { useApp } from "@/components/AppShell";

const levels = [
  ["MILD", "弱"],
  ["NORMAL", "標準"],
  ["SAVAGE", "強"],
] as const;

export default function SettingsPanel() {
  const { me, busy, changeSettings } = useApp();
  return (
    <section className="panel">
      <h2>ライバルとの距離感</h2>
      <p>強度を変えても、煽るのは行動だけ。</p>
      <div className="choices">
        {levels.map(([value, label]) => (
          <button
            key={value}
            aria-pressed={me?.roastIntensity === value}
            disabled={busy || !me}
            onClick={() => void changeSettings(value, me!.paused)}
          >
            {label}
          </button>
        ))}
      </div>
    </section>
  );
}
