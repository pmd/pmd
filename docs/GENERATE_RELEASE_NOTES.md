# Generate Release Notes Script

This script automatically generates release notes sections in `release_notes.md` from GitHub issues and pull requests assigned to a milestone.

This is a Ruby replacement for `.ci/tools/release-notes-generate.sh`.

## Prerequisites

- Ruby 2.5+
- GitHub API token (set as `GITHUB_TOKEN` environment variable, optional but recommended for higher rate limits)

## Usage

```bash
cd docs
export GITHUB_TOKEN="your_github_token_here"
ruby generate_release_notes.rb <last_version> <new_version>
```

### Example

```bash
ruby generate_release_notes.rb 7.30.0 7.31.0
```

## What It Does

1. **Fetches the milestone** - Looks for a GitHub milestone matching the new version
2. **Retrieves all closed issues** - Gets all issues and PRs assigned to that milestone
3. **Separates by type**:
   - **Fixed Issues** - Issues (non-PRs) grouped by language
   - **Merged PRs** - Pull requests without the `dependencies` label
   - **Dependency Updates** - Pull requests with the `dependencies` label
4. **Resolves author names** - Fetches real names for all PR authors using GraphQL batch queries (much faster!)
5. **Calculates statistics**:
   - Number of commits since the last release
   - Number of closed tickets & PRs (excluding dependency updates)
   - Days since the last release
6. **Updates release_notes.md** - Inserts the generated sections into the appropriate markers

## Performance

The script uses **GraphQL batch queries** to resolve author names, which is dramatically faster than individual REST API calls:
- Instead of making N API calls (one per author), it makes ~1 call with up to 50 authors at once
- For 20 authors: ~15 REST calls → ~1 GraphQL call
- Requires `GITHUB_TOKEN` for best performance

## Output Sections

The script updates the following sections in `docs/pages/release_notes.md`:

- `### ✨️ Merged pull requests` - PRs with authors and links
- `### 📦️ Dependency updates` - Dependency PRs (or "No dependency updates.")
- `### 📈️ Stats` - Statistics about the release

Each section is marked with:
```
<!-- content will be automatically generated, see /do-release.sh -->
```

## GitHub Token

Create a personal access token at https://github.com/settings/tokens with at least `public_repo` scope.

Then set it:

```bash
export GITHUB_TOKEN="ghp_xxx..."
```

Or add to your shell profile for persistent access.

## Troubleshooting

### "Milestone not found"

Ensure the milestone exists on GitHub with the exact version number (e.g., `7.31.0`).

### Git commands fail

The script uses `git log` to calculate stats. Ensure you're running it from within a git repository with the `pmd_releases/` tags (e.g., `pmd_releases/7.30.0`).

### Rate limiting

If you hit GitHub's rate limits, provide a `GITHUB_TOKEN`. Unauthenticated requests are limited to 60 per hour.

