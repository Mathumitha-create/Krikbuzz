import { openDB } from "idb";
import type { Match, Ball } from "../types";
const database = openDB("krikbuzz", 1, {
  upgrade(db) {
    db.createObjectStore("snapshots");
  },
});
export async function saveSnapshot(match: Match, balls: Ball[]) {
  await (
    await database
  ).put("snapshots", { match, balls, at: new Date().toISOString() }, match.id);
}
export async function loadSnapshot(
  id: string,
): Promise<{ match: Match; balls: Ball[]; at: string } | undefined> {
  return (await database).get("snapshots", id);
}
