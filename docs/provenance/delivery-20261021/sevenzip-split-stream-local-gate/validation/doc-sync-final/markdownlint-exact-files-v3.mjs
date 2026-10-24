import { createHash } from "node:crypto";
import { existsSync, readFileSync, statSync } from "node:fs";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const packageEntry = "D:/Dev/npm-cache/markdownlint/_npx/3c2a9ea6c4b6e0a2/node_modules/markdownlint/lib/exports-sync.mjs";
const { lint } = await import(pathToFileURL(packageEntry).href);
const configPath = resolve(".markdownlint-cli2.jsonc");
const configBytes = readFileSync(configPath);
const cliConfig = JSON.parse(configBytes.toString("utf8"));
const config = cliConfig.config;
if (!config || config.default !== true || config.MD013 !== false || config.MD060 !== false) {
  throw new Error("Repository markdownlint rules did not match the expected nested config");
}
const files = [
  "docs/PROJECT-PROGRESS.md",
  "docs/superpowers/plans/2026-10-11-delivery-remediation-plan.md"
];
const perFile = files.map((file) => {
  if (!existsSync(file)) {
    throw new Error(`Missing authorized target: ${file}`);
  }
  const source = readFileSync(file);
  const results = lint({ files: [file], config });
  if (!Object.prototype.hasOwnProperty.call(results, file)) {
    throw new Error(`markdownlint returned no per-file result entry: ${file}`);
  }
  const issues = results[file];
  return {
    path: file,
    checked: true,
    bytes: statSync(file).size,
    sourceSha256: createHash("sha256").update(source).digest("hex").toUpperCase(),
    issueCount: issues.length,
    issues
  };
});
const report = {
  engine: "markdownlint 0.41.1 sync API",
  packageEntry,
  configPath: ".markdownlint-cli2.jsonc",
  configSha256: createHash("sha256").update(configBytes).digest("hex").toUpperCase(),
  config,
  mode: "explicit file list; one API call per target; CLI2 globs not used",
  inputFileCount: files.length,
  checkedFileCount: perFile.filter((item) => item.checked).length,
  totalIssues: perFile.reduce((sum, item) => sum + item.issueCount, 0),
  perFile
};
console.log(JSON.stringify(report, null, 2));
if (report.inputFileCount !== 2 || report.checkedFileCount !== 2 || report.totalIssues !== 0) {
  process.exitCode = 1;
}