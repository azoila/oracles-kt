# Skills for coding agents

Agent skills for working with oracles-kt. Each skill is one `SKILL.md`, with
a `name` and `description` that tell an agent when to load it.

| Skill | Use it to |
|---|---|
| [oracles-explore](oracles-explore/SKILL.md) | Look at an area of a codebase, probe the real code, propose potential laws, and build the first oracle until it finds a bug or raises a design question. |
| [oracles-design](oracles-design/SKILL.md) | Write or change an oracle, or change production code an oracle owns: law block, model, histories, driver, check, calibrations, evidence, gaps. |
| [oracles-review](oracles-review/SKILL.md) | Review oracle work: does the oracle enforce its law, is it the right law, and did the work take a shortcut. |
| [oracles-evaluate-review](oracles-evaluate-review/SKILL.md) | Act on review findings: keep a ledger, confirm each claim, turn each bug into a family the oracle generates, fix it oracle first. |
| [oracles-setup](oracles-setup/SKILL.md) | Set up a Gradle/KMP repository: dependency, Gradle plugin, agent instructions, these skills, the first gap check. |

## Installing them in a repository

`oracles-setup` does this. By hand: copy each `skills/<name>/SKILL.md` from
the tag that matches the oracles-kt version in your build, into
`.claude/skills/<name>/SKILL.md` (Claude Code) and/or
`.agents/skills/<name>/SKILL.md` (other agents), and commit the copies:

```
v=0.3.2   # the oracles-kt version in your build
for s in oracles-explore oracles-design oracles-review oracles-evaluate-review oracles-setup; do
  mkdir -p .claude/skills/$s
  curl -fsSL "https://raw.githubusercontent.com/azoila/oracles-kt/v$v/skills/$s/SKILL.md" -o .claude/skills/$s/SKILL.md
done
```

The skills ship from 0.3.2. Copy them again when you upgrade oracles-kt, so the
skills describe the API you have.

In this repository, `.claude/skills/` holds one-line pointers to these files,
so an agent working on the kit or the samples loads the same text, and the
two cannot drift apart.

## Origin

These skills follow the method and structure of the TanStack Oracles agent
skills (<https://github.com/TanStack/oracles>, `packages/oracles/skills`),
rewritten for Kotlin, Gradle and the oracles-kt API. Where oracles-kt differs
on purpose (several laws per property, accepted equivalent mutants, Pitest),
the skills follow oracles-kt. See the parity table in the main README.

The upstream skills are under the MIT License:

```
MIT License

Copyright (c) 2026-present Tanner Linsley

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
