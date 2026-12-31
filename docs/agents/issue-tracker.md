# Issue Tracker: GitHub

[GitHub Issues](https://github.com/LaskasP/reservator/issues) is the sole tracker for planned, completed, and deferred work in `LaskasP/reservator`. Record implementation status, acceptance criteria, and dependencies there. Use the `gh` CLI for issue operations.

## Conventions

- Create: `gh issue create --title "..." --body-file <file> --label "..."`
- Read: `gh issue view <number> --comments`
- List: `gh issue list --state open --json number,title,body,labels,comments`
- Comment: `gh issue comment <number> --body "..."`
- Add/remove labels: `gh issue edit <number> --add-label "..."` or `--remove-label "..."`
- Close: `gh issue close <number> --comment "..."`

Run commands inside the repository so `gh` infers the remote. When an engineering skill says to publish to the issue tracker, create a GitHub issue. When it says to fetch the relevant ticket, use `gh issue view` including comments and labels.
