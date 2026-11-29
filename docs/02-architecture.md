# 02. アーキテクチャ

## 構成

```text
ブラウザ ── Next.js (BFF + 画面 + three-vrm) ── Spring Boot ── PostgreSQL
                                                  ├─ Claude API（本文生成）
                                                  ├─ VOICEVOX Engine（ローカル、音声合成）
                                                  └─ ローカルファイル（音声の保存）
```

- BFFは許可したパスだけを中継し、Originを確認する。ブラウザ→BFFとBFF→バックエンドは別のBasic認証。
- 本文は投稿リクエスト内で同期生成する。非同期ジョブ・リース・復旧の基盤は持たない。
- 生成器は `domain.RoastWriter` ポートの裏に置く。`LLM_PROVIDER` で `none`（定型文のみ、既定）と `stub`（外部通信なしの決定的な応答）を切り替える。Claude APIのアダプタは `ANTHROPIC_API_KEY` を用意してから追加する。
- 費用記録は別トランザクションで書き、投稿が失敗しても残す。所有者行のロックは `FOR NO KEY UPDATE` にして、その外部キー確認とぶつからないようにしている。
- 音声は再生要求時に合成し、保存してから返す（`GET /roasts/{id}/speech` が合成と口形タイミング、`/audio` がWAV）。同じ煽りの2回目以降は保存済みを返す。
- 音声の保存先は `backend/build/` ではなく、設定可能な永続ディレクトリ（`AUDIO_DIR`、既定はリポジトリ直下の `data/audio`、Git対象外）。
- 合成エンジンは `domain.SpeechSynthesizer` ポートの裏に置き、`VOICE_PROVIDER` で `none` / `stub` / `voicevox` を切り替える。

## バックエンドの分割

現在の `CoreService`（約760行）を責務ごとに分ける。

| パッケージ | 責務 |
|---|---|
| `goal` | 目標の作成・一覧・達成・取りやめ |
| `progress` | 報告・削除・冪等キー |
| `roast` | 煽りの生成（LLM / 定型文の選択）、文脈の組み立て、表示資格 |
| `llm` | Claude APIアダプタ、出力検証、費用計算 |
| `voice` | VOICEVOXアダプタ、音声と口形タイミングの保存 |
| `budget` | 実費の記録と月次上限の判定 |
| `safety` | 危険入力の検出、停止状態 |
| `settings` | 強度・停止・自動再生 |

外部サービスはインターフェース越しに呼び、テストではスタブに差し替える。

## フロントエンドの分割

`CoreApp.tsx`（約750行）を画面単位のコンポーネントに分ける。アバター描画（`lib/avatar/`）は画面から独立させ、VRMファイルと表情の対応を `profile` に閉じ込める。

## DBの変更（V4以降）

適用済みの V1〜V3 は書き換えず、追加のマイグレーションで変える。

- 削除: `roast_jobs`、`stub_video_submissions`、`generation_slot`、`budget_reservations`、`cost_entries`、`progress_logs.request_video`、`idempotency_keys.video_decision`、`roasts.response_status`
- 追加:
  - `llm_calls`（V5）— 呼び出しごとのモデル、プロンプト版、結果（OK/INVALID/REFUSED/FAILED）、入出力トークン、実費（micro USD）、推定かどうか、レイテンシ。生成元の報告を削除しても残す
  - `roasts` に `emotion`・`safety_flag`・`llm_call_id`（V5）
  - `roast_audio`（V7）— 煽りID、声、ファイルキー、長さ、口形タイミング（JSON）
  - `voices` に `engine`・`engine_style_id`（V7）
- 変更: ライバルの名前（V6）と声（V7、黒沢冴白）を登録済み
- F-07 の一言は `roasts.trigger = 'CHECK_IN'` として保存する（報告に紐づかない）

## APIの変更

- 投稿の `requestVideo` と応答の `videoDecision` / `videoUrl` / `VIDEO_*` 状態を削除する。
- 応答に `emotion` を追加する。
- `GET /roasts/{id}/speech` で音声URL・長さ・口形タイミング・クレジット（初回は合成）、`GET /roasts/{id}/audio` でWAVを返す。
- `POST /check-in` でアプリ起動時の一言を取得する（該当なしなら空）。
- 変更時は `backend/openapi.json` とフロントの生成型を同時に更新する。
