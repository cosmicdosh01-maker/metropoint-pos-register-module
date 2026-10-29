# How to contribute

About 40 people will push to this project. These rules are what keep that from turning into a pile of conflicts.
Read this once, then keep [docs/WORK-PACKAGES.md](docs/WORK-PACKAGES.md) open: it says which files are yours.

## The five rules

1. **Take one work package and edit only its files.** The table in `docs/WORK-PACKAGES.md` lists the exact files.
2. **One work package, one branch, one pull request.** Never push straight to `main`.
3. **Run `./mvnw test` before you push.** It must be green. It includes `ArchitectureTest`, which fails if you import something your package is not allowed to use.
4. **Do not touch shared files.** Anything in `pos/shell/`, `pos/shared/`, `pos/core/` or `css/base.css` belongs to the leads. Ask for a change in an issue.
5. **Do not rename or move files you do not own, and do not add libraries** to `pom.xml` without asking a lead.

## Your first push, step by step

You need Git and the Java setup from [docs/HOW-TO-RUN.md](docs/HOW-TO-RUN.md). Nothing else.

```bash
git clone https://github.com/<group>/<repository>.git
```

```bash
cd <repository>
```

```bash
git checkout -b wp/DEBT-4-debt-view
```

Name the branch `wp/` + your work package ID + a short name. Now edit **only your files**, then:

```bash
./mvnw test
```

```bash
git add .
```

```bash
git commit -m "DEBT-4: show promise-to-pay date on a debtor row"
```

```bash
git push -u origin wp/DEBT-4-debt-view
```

Git prints a link. Open it, press **Create pull request**, and fill in the template. A lead reviews it and merges it.

### Before you start working each day

```bash
git checkout main
```

```bash
git pull
```

```bash
git checkout wp/DEBT-4-debt-view
```

```bash
git merge main
```

This brings in everyone else's merged work so your branch does not drift. Because you only edit your own files, this
almost never conflicts.

## Claiming a work package

Open `docs/WORK-PACKAGES.md`, write your name in the **Owner** column of one row, and send that one-line change as
its own small pull request (branch `claim/<ID>`). Do this before you start, so two people do not take the same piece.
If you are stuck or cannot finish, say so in the group chat and un-claim it, so someone else can pick it up.

## Writing the code

- **Match what is there.** Look at a finished screen (`debt/ui/DebtView.java`) and a finished service (`debt/service/DebtPaymentService.java`) and write yours the same way.
- **Screens never touch the database.** A view calls a service. A service calls a repository. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- **Money is `BigDecimal`**, never `double`. Show it with `Format.money(...)`.
- **User-facing mistakes** (not enough stock, payment too big) throw `BusinessException` with a sentence the cashier can read. The screen shows it as written.
- **Every service rule gets a test.** Extend `PosDataTest` (see `test/debt/service/DebtPaymentServiceTest.java`).
- **Styling goes in your own file** in `css/` (for example `css/debt.css`) and is attached to your view with `@StyleSheet`. Do not add to `base.css`.
- **A new screen needs no shared file edited.** See "Adding a screen" in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Pull request checklist

The template asks for these:

- [ ] I changed only the files in my work package.
- [ ] `./mvnw test` passes on my machine.
- [ ] I added or updated tests for any rule I changed.
- [ ] For a screen change: a screenshot is attached.

## When something goes wrong

| Problem | What to do |
|---|---|
| `ArchitectureTest` fails | You imported a package you may not use. Read the message, it names the file. Ask a lead to move the shared part down to `core` or `shared`. |
| Merge conflict in a file that is not yours | You edited someone else's file. Undo your change to it (`git checkout main -- <path>`) and ask its owner. |
| Merge conflict in your own file | Someone else edited it. Ask who, and fix it together. |
| You committed `target/`, `node_modules` or generated files | `.gitignore` should stop this. Tell a lead before you push. |
| Build fails with "release version 25 not supported" | Your Java is older than 25. See `docs/HOW-TO-RUN.md`. |

## For the leads: setting up the repository

Do this once, from the project folder, with the finished base code:

```bash
git init
```

```bash
git add .
```

```bash
git commit -m "Base POS app, split into feature packages"
```

```bash
git branch -M main
```

```bash
git remote add origin https://github.com/<group>/<repository>.git
```

```bash
git push -u origin main
```

Then on GitHub:

1. **Settings, Collaborators:** add every member (or use an organisation team).
2. **Settings, Branches, add a rule for `main`:** require a pull request before merging, require 1 approval, and (once the build workflow has run once) require the **Build and test** check to pass.
3. **Issues:** create one issue per work package from the "Work package" template, so each person has a card to claim.
4. Pin the link to `docs/WORK-PACKAGES.md` in the group chat.

`.github/CODEOWNERS` is a template. Fill in real GitHub usernames per folder and uncomment it to get automatic review requests.
