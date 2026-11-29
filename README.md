# ROAST ME

ライバルに目標を宣言し、行動で言い返す、本人専用の習慣化アプリ。

2026-11-28に要件を再定義しました。ライバルがClaudeで生成した皮肉をVOICEVOXの声とVRMアバターで喋る方式に移行中です。現在動いているのは定型文による無料コアループです（旧動画スタブは削除済み）。仕様と作業順は [設計ドキュメント](docs/README.md) と [ロードマップ](docs/05-roadmap.md) を参照してください。

## ローカル起動

必要: JDK 25（Java 17向けにコンパイル）、Node.js 22、Docker Desktop。GradleはWrapperを使います。

```sh
python3 scripts/dev-env.py
docker compose up -d --wait
npm ci --prefix frontend
bash scripts/backend-dev.sh
```

別のターミナルで:

```sh
bash scripts/frontend-dev.sh
```

[http://localhost:3000](http://localhost:3000) を開き、生成された `.env` の `FRONTEND_USER` / `FRONTEND_PASSWORD` でログインします。`.env` はGit対象外で、既存ファイルを生成スクリプトが上書きすることはありません。値を共有・コミットしないでください。バックエンドは `127.0.0.1:8080`、DBは `127.0.0.1:54329` です。

通常投稿と達成は定型文で応答し、外部APIキーなしで利用できます。既存のDBで起動すると、マイグレーションV4が旧動画用のテーブル（ジョブ・予算予約・費用記録）を削除します。目標・報告・煽りは残ります。Dockerのデータは専用ボリュームに保存します。終了時は各サーバをCtrl+Cで止め、`docker compose stop` でDBを停止できます。

## AI応答の確認（スタブ）

外部APIを呼ばずに生成の流れを確かめるには、バックエンドを次のように起動します。報告への返答が「（スタブ応答・過去の報告N件を参照）」になり、設定画面に今月の生成費用（スタブは0）が表示されます。

```sh
LLM_PROVIDER=stub bash scripts/backend-dev.sh
```

## 声（VOICEVOX）

VOICEVOX.app（インストール済みのもの）に同梱のエンジンを起動してから、バックエンドを `VOICE_PROVIDER=voicevox` で起動します。報告への返答に「▶ 声で聞く」が出ます。合成した音声はリポジトリ直下の `data/audio/` に保存されます（Git対象外）。

```sh
/Applications/VOICEVOX.app/Contents/Resources/vv-engine/run --host 127.0.0.1 --port 50021
```

```sh
VOICE_PROVIDER=voicevox LLM_PROVIDER=stub bash scripts/backend-dev.sh
```

## 検証

```sh
(cd backend && ./gradlew test bootJar)
npm --prefix frontend run typecheck
npm --prefix frontend test
npm --prefix frontend run build
```

バックエンド統合テストはTestcontainersで専用PostgreSQLを起動します。通常利用のDBを操作しません。

ブラウザテストは上記のローカルサーバを起動後、以下で実行します。テスト名付きの目標をローカルDBに作成するため、専用の開発DBで実施してください。

```sh
(cd frontend && npx playwright install chromium && npx playwright test)
```

## API契約の更新

バックエンド起動後:

```sh
python3 scripts/export-openapi.py
frontend/node_modules/.bin/openapi-typescript backend/openapi.json -o frontend/src/lib/schema.d.ts
```

`backend/openapi.json` と生成した型を一緒に更新します。API変更の方針は [02-architecture.md](docs/02-architecture.md) を参照してください。

## アバターの確認

フロントエンド起動後、[http://localhost:3000/avatar-preview](http://localhost:3000/avatar-preview)を開いてください。既存のBasic認証でログインし、「再生する」「停止」「最初から再生」で約10秒の固定音声と口パクを確認できます。このページの試作にはバックエンドやDBの起動は不要です。

モデルの初回取得は約37MBです。音声クレジットとモデルの出典をページに表示しています。このページは旧試作で、VRM方式に置き換える予定です（[04](docs/04-avatar.md)）。アバター素材は`assets/avatar-prototype/`に置き、認証付きルートで配信します。
