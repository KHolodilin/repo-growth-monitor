export type RepoOption = {
  id: number;
  name: string;
  fullName: string;
};

export function RepositorySelection({
  repositories,
  selectedId,
  onSelect,
  loading = false,
  emptyMessage = "No repositories available for this owner.",
}: {
  repositories: RepoOption[];
  selectedId: number | null;
  onSelect: (id: number) => void;
  loading?: boolean;
  emptyMessage?: string;
}) {
  if (loading) {
    return (
      <div className="space-y-2" role="status">
        <p className="text-sm font-medium text-foreground">Repository</p>
        <p className="text-sm text-muted-foreground">Loading repositories…</p>
      </div>
    );
  }

  if (repositories.length === 0) {
    return (
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Repository</p>
        <p className="text-sm text-muted-foreground">{emptyMessage}</p>
      </div>
    );
  }

  return (
    <div className="space-y-2">
      <label className="text-sm font-medium text-foreground" htmlFor="badge-repository">
        Repository
      </label>
      <select
        id="badge-repository"
        className="w-full rounded-md border bg-card px-3 py-2 text-sm"
        value={selectedId ?? ""}
        onChange={(event) => onSelect(Number(event.target.value))}
      >
        <option value="" disabled>
          Select a repository
        </option>
        {repositories.map((repo) => (
          <option key={repo.id} value={repo.id}>
            {repo.name}
          </option>
        ))}
      </select>
    </div>
  );
}
