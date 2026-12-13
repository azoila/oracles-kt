#!/usr/bin/env python3
"""The gap check for an oracle (oracles-kt). See gap-check/gaps.sh and README.md."""
import collections
import glob
import json
import shutil
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = os.getcwd()
MANIFEST_VERSION = 1
DECL = re.compile(
    r"^(?:(?:public|internal|private|data|sealed|abstract|open|enum|value|inline|fun)\s+)*"
    r"(?:class|object|interface)\s+(\w+)",
    re.M,
)
NULL_BRANCH = re.compile(r"!!|\?\.|\?:|== null|!= null|\.let\b")
# Anything in a source line that compiles to a branch; a mutated conditional on a line with none, the compiler wrote.
CONDITION = re.compile(
    r"\b(if|when|while|for|is|in|as\?|takeIf|takeUnless|require|check|filter\w*|any|all|none|first\w*|last\w*|find\w*|count|contains\w*|is\w*Empty|isNullOr\w*)\b|==|!=|<|>|\?|!|&&|\|\|"
)
NULL_BRANCH_KIND = "null branch (likely equivalent)"
GENERATED_KIND = "compiler-generated (likely equivalent)"


def compiler_generated(line, file_lines, code, mutator, description):
    """Kotlin plumbing, not the code as written: a line past the end of the file (an inline
    function's body), the coroutine state machine's throwOnFailure, a null returned where a
    Unit function ends, or a conditional on a line with no condition in it (a suspend point)."""
    if line > file_lines:
        return True
    if "ResultKt::throwOnFailure" in description:
        return True
    if mutator == "NullReturnValsMutator" and (code in ("}", "return") or code.startswith("return@")):
        return True
    return "Conditional" in mutator and code != "" and not CONDITION.search(code.replace("->", ""))


def die(msg):
    print(f"oracle gaps: {msg}", file=sys.stderr)
    sys.exit(2)


def find_oracle(fqn):
    simple = fqn.rsplit(".", 1)[-1]
    hits = [h for h in glob.glob(f"**/src/*Test/kotlin/**/{simple}.kt", recursive=True) if "/build/" not in h]
    if len(hits) != 1:
        die(f"expected one source file for {fqn}, found {hits or 'none'}")
    return hits[0]


def read_manifest(fqn, module, platform, out_dir):
    """Runs the oracle's tests with ORACLE_MANIFEST_ONLY: each property writes
    its declaration and returns. Returns (owns, equivalent, ids), or None when
    nothing was written (an oracle built against oracles-kt 0.1.0)."""
    shutil.rmtree(out_dir, ignore_errors=True)
    task = "testAndroidHostTest" if platform == "android" else "jvmTest"
    project = ":" + module.replace("/", ":")
    env = dict(os.environ, ORACLE_MANIFEST_DIR=out_dir, ORACLE_MANIFEST_ONLY="1")
    cmd = ["./gradlew", "-q", f"{project}:{task}", "--tests", fqn, "--rerun"]
    run = subprocess.run(cmd, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    files = sorted(glob.glob(os.path.join(out_dir, "*.json")))
    if not files:
        if run.returncode != 0:
            die("could not run %s to read its manifest:\n%s" % (fqn, "\n".join(run.stdout.splitlines()[-25:])))
        return None
    owns, equivalent, ids = [], [], []
    for f in files:
        m = json.load(open(f))
        if m.get("manifestVersion") != MANIFEST_VERSION:
            die(f"{f}: manifest version {m.get('manifestVersion')}, this gap check reads {MANIFEST_VERSION} — use the gap check from the same oracles-kt release")
        ids.append(m["id"])
        owns += [o for o in m["owns"] if o not in owns]
        equivalent += [(e["file"], e["fragment"], e["why"]) for e in m["equivalent"]]
    return owns, equivalent, ids


def read_owns(path):
    src = open(path).read()
    m = re.search(r"\bowns\s*=\s*listOf\((.*?)\n\s*\)", src, re.S)
    if not m:
        die(f"{path} has no `owns = listOf(...)`")
    body = re.sub(r"//[^\n]*", "", m.group(1))
    items = [i.strip() for i in body.split(",") if i.strip()]
    owns = []
    for item in items:
        lit = re.fullmatch(r'"([^"$]+)"', item)
        if not lit:
            die(f"owns entry is not a literal string: {item} — list each one literally in the oracle")
        owns.append(lit.group(1))
    return owns


def read_equivalent(path):
    """`equivalent = listOf("File.kt | code fragment | why", ...)`: survivors judged and accepted."""
    src = open(path).read()
    m = re.search(r"\bequivalent\s*=\s*listOf\((.*?)\n\s*\)", src, re.S)
    if not m:
        return []
    out = []
    for lit in re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(1)):
        parts = [x.strip() for x in lit.replace('\\"', '"').split("|")]
        if len(parts) != 3:
            die(f"equivalent entry must be 'File.kt | code fragment | why': {lit}")
        out.append(tuple(parts))
    return out


def platform_of(mod):
    """Where the oracle's tests run: an Android host test when the module has Android code, else the JVM target."""
    forced = os.environ.get("ORACLE_GAPS_PLATFORM")
    if forced:
        return forced
    return "android" if os.path.isdir(f"{mod}/src/androidMain") or os.path.isdir(f"{mod}/src/androidHostTest") else "jvm"


PLATFORM = {
    # platform: (main classes dir, platform source set)
    "android": ("build/classes/kotlin/android/main", "androidMain"),
    "jvm": ("build/classes/kotlin/jvm/main", "jvmMain"),
}


def module_of(path):
    if "/src/" not in path:
        die(f"not a source path: {path}")
    return path.split("/src/")[0]


def classes_in(path):
    src = open(path).read()
    pkg = re.search(r"^package\s+([\w.]+)", src, re.M).group(1)
    base = os.path.basename(path)[:-3]
    names = [f"{pkg}.{base}Kt*"] + [f"{pkg}.{n}*" for n in DECL.findall(src)]
    return pkg, names


def main(args):
    oracle_fqn = args[0]
    oracle_path = find_oracle(oracle_fqn)
    oracle_module = module_of(oracle_path)
    simple = oracle_fqn.rsplit(".", 1)[-1]
    report = os.path.join(ROOT, oracle_module, "build/oracle-gaps", simple)
    # Only an oracleProperty or an OracleDeclaration writes a manifest; for a bare
    # forAllHistories the manifest run would play the whole oracle once for nothing.
    declared = re.search(r"\b(oracleProperty|OracleDeclaration)\b", open(oracle_path).read())
    manifest = declared and read_manifest(oracle_fqn, oracle_module, platform_of(oracle_module), os.path.join(report, "manifest"))
    if manifest:
        owns, equivalent, ids = manifest
        print(f"oracle gaps: read the manifest of {', '.join(ids)}", flush=True)
    else:
        why = "wrote no manifest (built against oracles-kt 0.1.0?)" if declared else "declares nothing (no oracleProperty or OracleDeclaration)"
        print(f"oracle gaps: {simple} {why}; reading the literal owns from {oracle_path}", flush=True)
        owns, equivalent = read_owns(oracle_path), read_equivalent(oracle_path)
    if not owns:
        die(f"{simple} owns nothing: list the production files it holds in `owns`")

    targets, mutable, sources, owned = [], [], [], []
    for entry in owns:
        path, _, fn = entry.partition("#")
        if not os.path.exists(path):
            die(f"owns entry names a missing file: {path}")
        pkg, names = classes_in(path)
        mod = module_of(path)
        targets += names
        classes_dir = f"{mod}/{PLATFORM[platform_of(mod)][0]}"
        if classes_dir not in mutable:
            mutable.append(classes_dir)
        for s in ("commonMain", PLATFORM[platform_of(mod)][1]):
            d = f"{mod}/src/{s}/kotlin"
            if os.path.isdir(d) and d not in sources:
                sources.append(d)
        owned.append((pkg, os.path.basename(path), fn or None, path))

    project = ":" + oracle_module.replace("/", ":")
    cmd = [
        "./gradlew", "-q", "--no-configuration-cache",
        "-I", os.path.join(os.path.dirname(os.path.abspath(__file__)), "pitest.init.gradle.kts"),
        f"{project}:oracleGapsScript",
        f"-PoracleProject={project}",
        f"-PoraclePlatform={platform_of(module_of(oracle_path))}",
        f"-PoracleTests={','.join(args)}",
        f"-PoracleTargets={','.join(sorted(set(targets)))}",
        f"-PoracleMutable={','.join(mutable)}",
        f"-PoracleSources={','.join(sources)}",
        f"-PoracleReport={report}",
        *([f"-PoracleJvmArgs={os.environ['ORACLE_GAPS_JVM_ARGS']}"] if os.environ.get("ORACLE_GAPS_JVM_ARGS") else []),
    ]
    print(f"oracle gaps: {simple} owns {len(owns)} entries in {len(mutable)} module(s); running Pitest…", flush=True)
    log = os.path.join(ROOT, oracle_module, "build", f"oracle-gaps-{simple}.log")
    os.makedirs(os.path.dirname(log), exist_ok=True)
    # Fixed seeds only: a mutant killed by a lucky random history one run and
    # missed the next would make the report differ between identical runs.
    env = dict(os.environ, ORACLE_FIXED_ONLY="1")
    with open(log, "w") as out:
        code = subprocess.call(cmd, stdout=out, stderr=subprocess.STDOUT, env=env)
    if code != 0:
        tail = open(log).read().splitlines()[-25:]
        die("Pitest run failed (log: %s)\n%s" % (log, "\n".join(tail)))
    summarize(report, owned, sources, simple, equivalent)


def owned_entry(owned, mutated_class, source_file, method):
    pkg = mutated_class.rsplit(".", 1)[0]
    for o_pkg, o_file, fn, path in owned:
        if o_pkg != pkg or o_file != source_file:
            continue
        if fn is None:
            return path, method.split("$")[0]
        name = fn.split(".")[-1]
        if method == name or method.startswith(name + "$"):
            return path, fn
    return None


def summarize(report, owned, sources, simple, equivalent):
    root = ET.parse(os.path.join(report, "mutations.xml")).getroot()
    lines_cache = {}

    def line_of(path, n):
        if path not in lines_cache:
            lines_cache[path] = open(path).read().splitlines()
        ls = lines_cache[path]
        return ls[n - 1].strip() if 0 < n <= len(ls) else ""

    counts = collections.defaultdict(collections.Counter)
    gaps = collections.defaultdict(list)
    for m in root.iter("mutation"):
        hit = owned_entry(owned, m.findtext("mutatedClass"), m.findtext("sourceFile"), m.findtext("mutatedMethod"))
        if not hit:
            continue
        path, fn = hit
        status = m.get("status")
        line = int(m.findtext("lineNumber"))
        text = line_of(path, line)
        mutator = m.findtext("mutator").rsplit(".", 1)[-1]
        if status in ("KILLED", "TIMED_OUT", "MEMORY_ERROR"):
            counts[fn]["killed"] += 1
            continue
        kind = "no coverage" if status == "NO_COVERAGE" else "survived"
        why = next((w for f, frag, w in equivalent if f == os.path.basename(path) and frag in text), None)
        if kind == "survived" and why:
            kind = "accepted"
            desc_extra = f" — accepted: {why}"
        elif kind == "survived" and "Conditional" in mutator and NULL_BRANCH.search(text):
            kind = NULL_BRANCH_KIND
        elif compiler_generated(line, len(lines_cache[path]), text, mutator, m.findtext("description")):
            kind = GENERATED_KIND
        counts[fn][kind] += 1
        desc = m.findtext("description") + (desc_extra if kind == "accepted" else "")
        gaps[fn].append((line, kind, desc, text, os.path.relpath(path)))

    kinds = ["killed", "survived", "no coverage", NULL_BRANCH_KIND, GENERATED_KIND, "accepted"]
    out = [f"# Oracle gaps — {simple}", "", "| function | " + " | ".join(kinds) + " |", "|---|" + "---|" * len(kinds)]
    clean = sorted(f for f in counts if set(counts[f]) == {"killed"})
    for fn in sorted((f for f in counts if f not in clean), key=lambda f: -(counts[f]["survived"] + counts[f]["no coverage"])):
        out.append(f"| {fn} | " + " | ".join(str(counts[fn][k]) for k in kinds) + " |")
    if clean:
        out.append(f"| *{len(clean)} more, all killed* | {sum(counts[f]['killed'] for f in clean)} |" + " 0 |" * (len(kinds) - 1))
    total = sum(sum(c.values()) for c in counts.values())
    real = sum(c["survived"] + c["no coverage"] for c in counts.values())
    totals = f"{total} owned mutants; {real} need a look (survived or not reached)."
    out += ["", totals, ""]
    for fn in sorted(gaps):
        rows = sorted(gaps[fn], key=lambda g: (g[1] != "survived", g[0]))
        out.append(f"## {fn}")
        for line, kind, desc, text, path in rows:
            out.append(f"- `{path}:{line}` **{kind}** — {desc}  \n  `{text}`")
        out.append("")
    with open(os.path.join(report, "summary.md"), "w") as f:
        f.write("\n".join(out))
    print("\n".join(out[: out.index(totals) + 1]))
    print(f"\nFull report: {os.path.relpath(report)}/summary.md (HTML: index.html)")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        die("usage: gap-check/gaps.sh <oracle test class FQN> [more test classes…]")
    main(sys.argv[1:])
