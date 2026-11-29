"use client";
import {
  useInfiniteQuery,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useApp } from "@/components/AppShell";
import RoastText from "@/components/RoastText";
import { api } from "@/lib/api";
import { progressForm } from "@/lib/forms";
import {
  progressCategories,
  type Goal,
  type GoalResult,
  type ProgressResult,
  type Roast,
  type Timeline,
} from "@/lib/types";

function todayInTokyo() {
  return new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Tokyo" }).format(
    new Date(),
  );
}

export default function GoalDetail({ goalId }: { goalId: string }) {
  const router = useRouter();
  const client = useQueryClient();
  const { me } = useApp();
  // The latest reply (from declaring, reporting or winning) shown next to the rival.
  const [reply, setReply] = useState<Roast | null>(() => {
    const carried = client.getQueryData<Roast | null>(["reply", goalId]);
    client.removeQueries({ queryKey: ["reply", goalId] });
    return carried ?? null;
  });
  const goal = useQuery({
    queryKey: ["goal", goalId],
    queryFn: () => api<Goal>(`/goals/${goalId}`),
  });
  if (goal.error)
    return (
      <div className="error" role="alert">
        読み込みに失敗しました。サーバの起動を確認してください。
      </div>
    );
  if (!goal.data) return <p>読み込み中…</p>;
  const g = goal.data;
  const shown = reply?.visibility === "VISIBLE" ? reply : null;
  return (
    <>
      <button className="back" onClick={() => router.push("/")}>
        ← 目標一覧
      </button>
      <div className="heading">
        <div>
          <p className="eyebrow orange">YOUR CHALLENGE</p>
          <h1>{g.title}</h1>
          <p className="criteria">勝利条件 / {g.successCriteria}</p>
          <p>{g.description}</p>
          {g.deadline && (
            <p>
              期限: {g.deadline}
              {g.status === "ACTIVE" && g.deadline < todayInTokyo()
                ? "（期限を過ぎています。引き続き取り組めます）"
                : ""}
            </p>
          )}
        </div>
      </div>
      <section className="rival">
        <div className="rival-symbol" aria-hidden="true">
          R<span>↗</span>
        </div>
        <div>
          <p className="eyebrow">
            YOUR RIVAL{me?.persona.name ? ` / ${me.persona.name}` : ""}
          </p>
          {shown ? (
            <RoastText initial={shown} />
          ) : (
            <p className="quote">
              {me?.paused
                ? "今は記録に集中しよう。"
                : g.status === "ACHIEVED"
                  ? "今回は、あなたの勝ち。"
                  : "次の一歩、見せてよ。"}
            </p>
          )}
          <small>
            {me?.generation.enabled ? "" : "AIは未接続です。定型文で返します。"}
            {me?.speech.creditText ? ` 声: ${me.speech.creditText}` : ""}
          </small>
        </div>
      </section>
      {g.status === "ACTIVE" ? (
        <div className="detail-grid">
          <ProgressForm goalId={goalId} onReply={setReply} />
          <FinishPanel goalId={goalId} onReply={setReply} />
        </div>
      ) : (
        <p className="notice">
          {g.status === "ACHIEVED"
            ? "目標を達成しました。おめでとう。"
            : "この目標は取りやめました。記録はここに残ります。"}
        </p>
      )}
      <History goalId={goalId} onHide={() => setReply(null)} />
    </>
  );
}

function ProgressForm({
  goalId,
  onReply,
}: {
  goalId: string;
  onReply: (roast: Roast) => void;
}) {
  const { busy, run } = useApp();
  const [category, setCategory] = useState("PARTIAL");
  const [body, setBody] = useState("");
  const [invalid, setInvalid] = useState(false);
  return (
    <section className="panel">
      <h2>今日、どこまで進んだ？</h2>
      {invalid && (
        <div className="error" role="alert">
          進捗本文を1〜1000字で入力してください。
        </div>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const parsed = progressForm.safeParse({
            body,
            progressCategory: category,
          });
          setInvalid(!parsed.success);
          if (!parsed.success) return;
          void run(
            `${goalId}:${JSON.stringify(parsed.data)}`,
            (key) =>
              api<ProgressResult>(`/goals/${goalId}/progress`, {
                method: "POST",
                key,
                body: parsed.data,
              }),
            (r) => {
              if (r.roast) onReply(r.roast);
              setBody("");
            },
          );
        }}
      >
        <div className="choices">
          {progressCategories.map(([value, label]) => (
            <button
              type="button"
              key={value}
              aria-pressed={category === value}
              onClick={() => setCategory(value)}
            >
              {label}
            </button>
          ))}
        </div>
        <label>
          進捗の報告
          <textarea
            value={body}
            onChange={(e) => setBody(e.target.value)}
            required
            maxLength={1000}
            placeholder="できたこと、できなかったこと。そのままでいい。"
          />
        </label>
        <button className="primary" disabled={busy}>
          {busy ? "記録中…" : "進捗を報告する →"}
        </button>
      </form>
    </section>
  );
}

function FinishPanel({
  goalId,
  onReply,
}: {
  goalId: string;
  onReply: (roast: Roast) => void;
}) {
  const { busy, run } = useApp();
  return (
    <section className="panel win">
      <p className="eyebrow">YOU DECIDE THE FINISH.</p>
      <h2>
        やり切ったなら、
        <br />
        勝利を宣言しよう。
      </h2>
      <p>
        判定するのはあなた自身。
        <br />
        ライバルに負けを認めさせよう。
      </p>
      <button
        disabled={busy}
        onClick={() =>
          void run(
            `achieve:${goalId}`,
            (key) =>
              api<GoalResult>(`/goals/${goalId}/achieve`, {
                method: "POST",
                key,
              }),
            (r) => r.roast && onReply(r.roast),
          )
        }
      >
        達成した。文句ある？ ↗
      </button>
      <button
        className="quiet"
        disabled={busy}
        onClick={() => {
          if (
            confirm(
              "この目標を取りやめます。記録は残りますが、再開はできません。",
            )
          )
            void run(`abandon:${goalId}`, (key) =>
              api(`/goals/${goalId}/abandon`, { method: "POST", key }),
            );
        }}
      >
        この目標を取りやめる
      </button>
    </section>
  );
}

function History({ goalId, onHide }: { goalId: string; onHide: () => void }) {
  const { busy, run, hideRoasts } = useApp();
  const timeline = useInfiniteQuery({
    queryKey: ["timeline", goalId],
    initialPageParam: null as string | null,
    queryFn: ({ pageParam, signal }) =>
      api<Timeline>(
        `/goals/${goalId}/timeline?limit=20${pageParam ? "&cursor=" + encodeURIComponent(pageParam) : ""}`,
        { signal },
      ),
    getNextPageParam: (page) => page.nextCursor ?? undefined,
  });
  const items = timeline.data?.pages.flatMap((page) => page.items);
  return (
    <section className="history">
      <h2>
        これまでの足跡 <small>YOUR RECORD</small>
      </h2>
      {timeline.error && (
        <div className="error" role="alert">
          履歴を読み込めませんでした。
        </div>
      )}
      {items?.map((item) => (
        <article key={`${item.type}:${item.data.id}`}>
          <time>{new Date(item.at).toLocaleString("ja-JP")}</time>
          <div>
            <span className="eyebrow">
              {item.type === "ROAST"
                ? "RIVAL"
                : item.type === "PROGRESS"
                  ? "YOU"
                  : "START"}
            </span>
            {"text" in item.data ? (
              <RoastText initial={item.data as Roast} />
            ) : (
              <p>
                {"body" in item.data ? item.data.body : "目標を宣言しました。"}
              </p>
            )}
          </div>
          {item.type === "PROGRESS" && (
            <button
              className="quiet"
              disabled={busy}
              onClick={() => {
                if (
                  confirm(
                    "この報告と、これを参照する煽りを非表示にします。発生済みの費用は戻りません。",
                  )
                ) {
                  hideRoasts();
                  onHide();
                  void run(`delete:${item.data.id}`, () =>
                    api(`/goals/${goalId}/progress/${item.data.id}`, {
                      method: "DELETE",
                    }),
                  );
                }
              }}
            >
              削除
            </button>
          )}
        </article>
      ))}
      {timeline.hasNextPage && (
        <button
          className="quiet"
          disabled={timeline.isFetchingNextPage}
          onClick={() => void timeline.fetchNextPage()}
        >
          もっと見る
        </button>
      )}
    </section>
  );
}
