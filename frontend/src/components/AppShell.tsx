"use client";
import {
  useQuery,
  useQueryClient,
  type InfiniteData,
  type QueryClient,
} from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { createContext, useContext, useEffect, useRef, useState } from "react";
import { api, operationKey } from "@/lib/api";
import { stopAllMedia } from "@/lib/media";
import type { Me, Roast, Timeline } from "@/lib/types";

type App = {
  me: Me | undefined;
  busy: boolean;
  /** Run a state-changing request once per logical action (stable Idempotency-Key). */
  run<T>(
    signature: string,
    request: (key: string) => Promise<T>,
    done?: (value: T) => void,
  ): Promise<void>;
  /** Stop playback and hide cached roasts before showing less (pause, deletion). */
  hideRoasts(): void;
  changeSettings(level: string, paused: boolean): Promise<void>;
};

const AppContext = createContext<App | null>(null);

export function useApp() {
  const app = useContext(AppContext);
  if (!app) throw new Error("useApp must be used inside AppShell");
  return app;
}

const channelName = "roast-settings";

function suppressCachedRoasts(client: QueryClient) {
  client.setQueriesData<Roast>({ queryKey: ["roast"] }, (old) =>
    old ? { ...old, visibility: "SUPPRESSED", text: null } : old,
  );
  client.setQueriesData<InfiniteData<Timeline>>(
    { queryKey: ["timeline"] },
    (old) =>
      old
        ? {
            ...old,
            pages: old.pages.map((page) => ({
              ...page,
              items: page.items.filter((item) => item.type !== "ROAST"),
            })),
          }
        : old,
  );
}

export default function AppShell({ children }: { children: React.ReactNode }) {
  const client = useQueryClient();
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const op = useRef<{ signature: string; key: string } | null>(null);
  const me = useQuery({
    queryKey: ["me"],
    queryFn: () => api<Me>("/me"),
    refetchInterval: 5000,
  });

  // Another tab changed settings: stop and hide here too, then re-fetch.
  useEffect(() => {
    const channel = new BroadcastChannel(channelName);
    channel.onmessage = () => {
      stopAllMedia();
      suppressCachedRoasts(client);
      void client.invalidateQueries();
    };
    return () => channel.close();
  }, [client]);

  async function run<T>(
    signature: string,
    request: (key: string) => Promise<T>,
    done?: (value: T) => void,
  ) {
    setBusy(true);
    setError("");
    op.current = operationKey(op.current, signature);
    try {
      const value = await request(op.current.key);
      op.current = null;
      done?.(value);
      await client.invalidateQueries();
    } catch (e) {
      setError(e instanceof Error ? e.message : "操作に失敗しました。");
    } finally {
      setBusy(false);
    }
  }

  function hideRoasts() {
    stopAllMedia();
    void client.cancelQueries();
    suppressCachedRoasts(client);
  }

  async function changeSettings(level: string, paused: boolean) {
    hideRoasts();
    const channel = new BroadcastChannel(channelName);
    channel.postMessage("invalidate");
    channel.close();
    await run(
      `settings:${level}:${paused}`,
      () =>
        api("/me/settings", {
          method: "PUT",
          body: { roastIntensity: level, paused },
        }),
      () =>
        setNotice(
          paused
            ? "煽りを停止しました。記録は続けられます。"
            : "設定を更新しました。",
        ),
    );
  }

  const data = me.data;
  const resumeLocked =
    !!data?.safety.autoPaused &&
    !!data.safety.resumeAllowedAt &&
    Date.parse(data.safety.resumeAllowedAt) > Date.now();

  return (
    <AppContext.Provider
      value={{ me: data, busy, run, hideRoasts, changeSettings }}
    >
      <div className="shell">
        <aside>
          <Link className="brand" href="/">
            ROAST<span>ME</span>
            <small>行動で、言い返せ。</small>
          </Link>
          <div className="nav-label">YOUR ARENA</div>
          <button className="nav active" onClick={() => router.push("/")}>
            ↗ 目標一覧
          </button>
          <button className="nav" onClick={() => router.push("/settings")}>
            ⚙ 強度と設定
          </button>
          <div className="side-bottom">
            <span className="dot" /> PRIVATE SPACE
            <p>あなたとライバルだけの場所。</p>
          </div>
        </aside>
        <main>
          <header>
            <span className="eyebrow">THE NEXT MOVE IS YOURS.</span>
            <Link className="mobile-settings" href="/settings">
              設定
            </Link>
            <button
              className={data?.paused ? "resume" : "stop"}
              disabled={busy || !data || resumeLocked}
              onClick={() =>
                void changeSettings(data!.roastIntensity, !data!.paused)
              }
            >
              {data?.paused ? "煽りを再開する" : "煽りを停止する"}
            </button>
          </header>
          {error && (
            <div className="error" role="alert">
              {error}
            </div>
          )}
          {me.error && (
            <div className="error" role="alert">
              読み込みに失敗しました。サーバの起動を確認してください。
            </div>
          )}
          {notice && (
            <p className="notice" role="status">
              {notice}
            </p>
          )}
          {data?.paused && (
            <div className="paused">
              煽りは停止中です。目標の記録・達成は引き続き使えます。
              {data.safety.autoPaused && data.safety.resumeAllowedAt && (
                <p>
                  再開できる日時:{" "}
                  {new Date(data.safety.resumeAllowedAt).toLocaleString(
                    "ja-JP",
                  )}
                </p>
              )}
            </div>
          )}
          {children}
          <footer className="disclaimer">
            このアプリはあなたの行動を煽ります。強度は変更でき、いつでも停止できます。
          </footer>
        </main>
      </div>
    </AppContext.Provider>
  );
}
