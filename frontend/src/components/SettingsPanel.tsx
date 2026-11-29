"use client";
import { useApp } from "@/components/AppShell";

const levels = [
  ["MILD", "弱"],
  ["NORMAL", "標準"],
  ["SAVAGE", "強"],
] as const;

function usd(micro: number) {
  return new Intl.NumberFormat("en-US", {
    style: "currency",
    currency: "USD",
    maximumFractionDigits: 4,
  }).format(micro / 1_000_000);
}

export default function SettingsPanel() {
  const { me, busy, changeSettings } = useApp();
  return (
    <>
      <Panel me={me} busy={busy} changeSettings={changeSettings} />
      {me && (
        <section className="panel">
          <h2>ライバルの頭脳</h2>
          <p>
            {me.generation.enabled
              ? "報告のたびにAIが返答を考えます。失敗したときや上限に達したときは定型文で返します。"
              : "AIは未接続です。定型文で返答します。"}
          </p>
          <p>
            {me.speech.enabled
              ? `声: ${me.speech.creditText}`
              : "声は未設定です（VOICEVOXを起動し、VOICE_PROVIDER=voicevox で起動すると喋ります）。"}
          </p>
          <p>
            今月の生成費用（日本時間）:{" "}
            {usd(me.generation.monthlySpentMicroUsd)} /{" "}
            {usd(me.generation.monthlyLimitMicroUsd)}
          </p>
        </section>
      )}
    </>
  );
}

function Panel({
  me,
  busy,
  changeSettings,
}: Pick<ReturnType<typeof useApp>, "me" | "busy" | "changeSettings">) {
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
