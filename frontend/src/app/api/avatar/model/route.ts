import { readFile } from "node:fs/promises";
import path from "node:path";
import { authenticated } from "@/lib/auth";

export const runtime = "nodejs";

/** The rival's VRM: AVATAR_MODEL_PATH, or assets/avatar/keita.vrm by default. */
function modelPath() {
  const configured = process.env.AVATAR_MODEL_PATH;
  return configured
    ? path.resolve(process.cwd(), "..", configured)
    : path.resolve(process.cwd(), "../assets/avatar/keita.vrm");
}

export async function GET(request: Request) {
  if (!authenticated(request.headers.get("authorization")))
    return new Response(null, { status: 401 });
  try {
    const bytes = await readFile(modelPath());
    return new Response(bytes, {
      headers: {
        "Content-Type": "model/gltf-binary",
        "Content-Length": String(bytes.length),
        "Cache-Control": "private, no-store",
        "X-Content-Type-Options": "nosniff",
      },
    });
  } catch {
    return new Response("VRMモデルがまだありません。", { status: 404 });
  }
}
