"use client";
import { useInfiniteQuery } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api } from "@/lib/api";
import type { GoalList as GoalPage } from "@/lib/types";

const filters = [
  ["ACTIVE", "進行中"],
  ["ACHIEVED", "達成済み"],
  ["ABANDONED", "取りやめ"],
] as const;

const statusLabel: Record<string, string> = {
  ACTIVE: "IN PROGRESS",
  ACHIEVED: "YOU WON",
  ABANDONED: "CLOSED",
};

export default function GoalList() {
  const router = useRouter();
  const [filter, setFilter] = useState<string>("ACTIVE");
  const goals = useInfiniteQuery({
    queryKey: ["goals", filter],
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) =>
      api<GoalPage>(
        `/goals?status=${filter}&limit=20${pageParam ? "&cursor=" + encodeURIComponent(pageParam) : ""}`,
      ),
    getNextPageParam: (page) => page.nextCursor ?? undefined,
  });
  const items = goals.data?.pages.flatMap((page) => page.items);
  return (
    <>
      <div className="heading">
        <div>
          <p className="eyebrow orange">MAKE YOUR MOVE</p>
          <h1>
            宣言は、もういい。
            <br />
            <span>次は行動で見せよう。</span>
          </h1>
          <p>小さな一歩でもいい。ライバルに言い返す材料を、ここに。</p>
        </div>
        <button className="primary" onClick={() => router.push("/goals/new")}>
          ＋ 目標を宣言する
        </button>
      </div>
      <div className="tabs">
        {filters.map(([value, label]) => (
          <button
            key={value}
            aria-pressed={filter === value}
            onClick={() => setFilter(value)}
          >
            {label}
          </button>
        ))}
      </div>
      {goals.error && (
        <div className="error" role="alert">
          読み込みに失敗しました。サーバの起動を確認してください。
        </div>
      )}
      <div className="goals">
        {items?.map((g) => (
          <button
            className="goal-card"
            key={g.id}
            onClick={() => router.push(`/goals/${g.id}`)}
          >
            <div className="card-top">
              <span>{statusLabel[g.status]}</span>
              <span>↗</span>
            </div>
            <h2>{g.title}</h2>
            <p>{g.successCriteria}</p>
            <footer>
              {g.deadline ? `期限 ${g.deadline}` : "自分のペースで、前へ。"}
            </footer>
          </button>
        ))}
      </div>
      {goals.isLoading && <p>読み込み中…</p>}
      {items?.length === 0 && (
        <section className="empty">
          <span>01 / DECLARE</span>
          <h2>最初の勝負を、始めよう。</h2>
          <p>
            何ができたら、あなたの勝ち？
            <br />
            勝利条件を決めて、ライバルに宣言しよう。
          </p>
          <button onClick={() => router.push("/goals/new")}>
            目標をつくる →
          </button>
        </section>
      )}
      {goals.hasNextPage && (
        <button
          className="quiet"
          disabled={goals.isFetchingNextPage}
          onClick={() => void goals.fetchNextPage()}
        >
          目標をもっと見る
        </button>
      )}
      <div className="rule">
        <strong>HOW IT WORKS</strong>
        <span>01 宣言する</span>
        <span>02 行動して報告</span>
        <span>03 達成して勝つ</span>
      </div>
    </>
  );
}
