"use client";
import { useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useApp } from "@/components/AppShell";
import { api } from "@/lib/api";
import { goalForm } from "@/lib/forms";
import type { GoalResult } from "@/lib/types";

export default function GoalForm() {
  const router = useRouter();
  const client = useQueryClient();
  const { busy, run } = useApp();
  const [invalid, setInvalid] = useState(false);
  return (
    <section className="panel form-panel">
      <button className="back" onClick={() => router.push("/")}>
        ← 目標一覧
      </button>
      <p className="eyebrow orange">DECLARE YOUR WIN</p>
      <h1>
        何ができたら、
        <br />
        あなたの勝ち？
      </h1>
      {invalid && (
        <div className="error" role="alert">
          必須項目と文字数を確認してください。
        </div>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const data = new FormData(e.currentTarget);
          const parsed = goalForm.safeParse({
            title: data.get("title"),
            successCriteria: data.get("criteria"),
            description: data.get("description"),
            deadline: data.get("deadline") || null,
          });
          setInvalid(!parsed.success);
          if (!parsed.success) return;
          void run(
            JSON.stringify(parsed.data),
            (key) =>
              api<GoalResult>("/goals", {
                method: "POST",
                key,
                body: parsed.data,
              }),
            (r) => {
              // Show the rival's reply to the declaration on the goal page.
              client.setQueryData(["reply", r.goal!.id], r.roast ?? null);
              router.push(`/goals/${r.goal!.id}`);
            },
          );
        }}
      >
        <label>
          目標のタイトル
          <input
            name="title"
            required
            maxLength={100}
            placeholder="例: 参考書を終える"
          />
        </label>
        <label>
          勝利条件
          <textarea
            name="criteria"
            required
            maxLength={1000}
            placeholder="例: 参考書を1冊、最後まで解く"
          />
        </label>
        <label>
          取り組み方・宣言
          <textarea
            name="description"
            maxLength={1000}
            placeholder="例: 毎日30分取り組む"
          />
        </label>
        <label>
          期限（任意）
          <input type="date" name="deadline" />
        </label>
        <p className="muted">
          宣言は後から編集できません。変更したい場合は取りやめて、新しい目標を作成します。
        </p>
        <button className="primary" disabled={busy}>
          {busy ? "記録中…" : "この目標を宣言する →"}
        </button>
      </form>
    </section>
  );
}
