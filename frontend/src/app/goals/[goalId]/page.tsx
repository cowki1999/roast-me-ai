import AppShell from "@/components/AppShell";
import GoalDetail from "@/components/GoalDetail";

export default async function Goal({
  params,
}: {
  params: Promise<{ goalId: string }>;
}) {
  const { goalId } = await params;
  return (
    <AppShell>
      <GoalDetail key={goalId} goalId={goalId} />
    </AppShell>
  );
}
