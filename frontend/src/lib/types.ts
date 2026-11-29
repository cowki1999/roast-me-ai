import type { components } from "@/lib/schema";

export type Goal = components["schemas"]["Goal"];
export type GoalList = components["schemas"]["GoalList"];
export type Roast = components["schemas"]["Roast"];
export type Me = components["schemas"]["Me"];
export type Timeline = components["schemas"]["Timeline"];
export type GoalResult = components["schemas"]["GoalResult"];
export type ProgressResult = components["schemas"]["ProgressResult"];
export type Speech = components["schemas"]["Speech"];

export const progressCategories = [
  ["DONE", "できた"],
  ["PARTIAL", "一部できた"],
  ["NOT_DONE", "できなかった"],
  ["REST", "意図的な休み"],
  ["UNWELL", "体調不良"],
] as const;
