import Executor from "native/terminal/Executor";
import externalFs from "fileSystem/externalFs";
import openFolder from "lib/openFolder";
import {
	resolveTerminalPath,
	getSuggestedRunCommand,
	quoteRunShellArgument,
} from "./runTarget";

let panel;
let output;
let commandInput;
let cwdInput;
let status;
let activeSession = null;
let activeStage = null;
let currentProjectKey = null;
let currentWorkingDirectory = null;
let lastCommand = null;

const SETTINGS_PREFIX = "acode.editorRun.project.";

function getSafTreeRoot(uri) {
	try {
		const parsed = new URL(uri);
		if (parsed.protocol !== "content:") return null;
		const marker = "/tree/";
		const markerIndex = parsed.pathname.indexOf(marker);
		const treeId =
			markerIndex >= 0
				? parsed.pathname.slice(markerIndex + marker.length).split("/")[0]
				: null;
		return treeId ? `${parsed.protocol}//${parsed.host}/tree/${treeId}` : null;
	} catch (_) {
		return null;
	}
}

function projectFor(file) {
	const folder = openFolder.find(file.uri);
	const rootUri = folder?.url || getSafTreeRoot(file.uri);
	const key = rootUri || file.location || file.uri;
	return { folder, rootUri, key };
}

function loadSettings(key) {
	try {
		return JSON.parse(localStorage.getItem(SETTINGS_PREFIX + key) || "{}");
	} catch (_) {
		return {};
	}
}

function saveSettings() {
	if (!currentProjectKey || !commandInput) return;
	const previous = loadSettings(currentProjectKey);
	localStorage.setItem(
		SETTINGS_PREFIX + currentProjectKey,
		JSON.stringify({
			...previous,
			command: commandInput.value.trim(),
			customCommand: commandInput.dataset.custom === "true",
			workingDirectory: cwdInput.value.trim(),
		}),
	);
}

function appendOutput(type, data) {
	if (!output) return;
	const line = document.createElement("span");
	line.className = "run-output-" + (type === "stderr" ? "error" : type);
	line.textContent = String(data);
	output.append(line);
	output.scrollTop = output.scrollHeight;
}

function setStatus(value) {
	if (status) status.textContent = value;
}

function createPanel() {
	if (panel) return panel;
	panel = document.createElement("section");
	panel.className = "acode-run-panel";
	panel.innerHTML = `
		<div class="acode-run-toolbar">
			<strong>Run output</strong><span class="acode-run-status">Ready</span>
			<button type="button" data-run="run">Run</button>
			<button type="button" data-run="stop">Stop</button>
			<button type="button" data-run="restart">Restart</button>
			<button type="button" data-run="sync">Sync files</button>
			<button type="button" data-run="close" aria-label="Close run panel">×</button>
		</div>
		<div class="acode-run-command">
			<label>Command</label><input class="acode-run-command-input" type="text" spellcheck="false" autocapitalize="off" autocomplete="off" />
			<label>Working directory</label><input class="acode-run-cwd-input" type="text" spellcheck="false" autocapitalize="off" autocomplete="off" />
			<button type="button" data-run="save">Save</button>
		</div>
		<pre class="acode-run-output" aria-live="polite"></pre>`;
	output = panel.querySelector(".acode-run-output");
	status = panel.querySelector(".acode-run-status");
	commandInput = panel.querySelector(".acode-run-command-input");
	commandInput.addEventListener("input", () => {
		commandInput.dataset.custom = "true";
	});
	cwdInput = panel.querySelector(".acode-run-cwd-input");
	cwdInput.addEventListener("input", () => {
		cwdInput.dataset.changed = "true";
	});
	panel.addEventListener("click", async (event) => {
		const action = event.target.closest("[data-run]")?.dataset.run;
		if (!action) return;
		try {
			if (action === "run") await runActiveFile();
			if (action === "stop") await stopRun();
			if (action === "restart") await restartRun();
			if (action === "sync") await syncStage();
			if (action === "save") saveSettings();
			if (action === "close") panel.hidden = true;
		} catch (error) {
			appendOutput("stderr", `\n[Run] ${error?.message || error}\n`);
			setStatus("Error");
		}
	});
	const style = document.createElement("style");
	style.textContent = `
		.acode-run-panel{display:flex;flex:0 0 220px;flex-direction:column;min-height:180px;max-height:42vh;background:var(--secondary-color,var(--background-color));border-top:1px solid var(--border-color);color:var(--primary-text-color);font:13px system-ui;overflow:hidden}
		.acode-run-panel[hidden]{display:none}
		.acode-run-toolbar,.acode-run-command{display:flex;align-items:center;gap:8px;padding:8px;flex-wrap:wrap}
		.acode-run-toolbar strong{margin-right:auto}
		.acode-run-status{opacity:.7}
		.acode-run-panel button{background:var(--button-background,var(--surface-color));color:inherit;border:1px solid var(--border-color);border-radius:5px;padding:5px 9px}
		.acode-run-command input{flex:1;min-width:120px;background:var(--background-color);color:inherit;border:1px solid var(--border-color);padding:7px;border-radius:5px}
		.acode-run-output{margin:0;padding:10px;overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere;flex:1;background:#101114;color:#d8dee9;font:12px/1.5 monospace}
		.run-output-stderr,.run-output-error{color:#ff8b8b}
	`;
	document.head.append(style);
	return panel;
}

function mountPanel() {
	const manager = editorManager;
	const pane = manager?.activePane;
	if (!pane?.content)
		throw new Error("The active editor pane is not available.");
	const target = createPanel();
	if (target.parentElement !== pane.content) pane.content.append(target);
	target.hidden = false;
}

async function resolveTarget(file, project) {
	try {
		const directFilePath = await resolveTerminalPath(file.uri);
		const cwd = project.rootUri
			? await resolveTerminalPath(project.rootUri)
			: directFilePath.slice(0, directFilePath.lastIndexOf("/")) || "/";
		return { filePath: directFilePath, cwd, staged: false };
	} catch (error) {
		if (
			error?.code !== "RUN_PATH_NOT_DIRECTLY_ACCESSIBLE" ||
			!file.uri.startsWith("content:")
		)
			throw error;
		const staged = await externalFs.stageTerminalWorkspace(
			project.rootUri || file.uri,
			file.uri,
		);
		activeStage = staged;
		appendOutput(
			"stdout",
			"[Run] SAF project staged into terminal-visible storage. Changes will be synchronized back when the process exits or when you tap Sync files.\\n",
		);
		return { filePath: staged.filePath, cwd: staged.rootPath, staged: true };
	}
}

async function getProjectCommand(rootPath) {
	try {
		const manifest = await Executor.execute(
			`cd ${quoteRunShellArgument(rootPath)} && cat package.json 2>/dev/null || true`,
			true,
		);
		if (typeof manifest !== "string" || !manifest.trim().startsWith("{"))
			return null;
		const packageJson = JSON.parse(manifest);
		const scripts = packageJson.scripts || {};
		if (scripts.dev) return "npm run dev";
		if (scripts.start) return "npm start";
		if (packageJson.main)
			return `node ${quoteRunShellArgument(packageJson.main)}`;
		return null;
	} catch (_) {
		return null;
	}
}

async function runActiveFile() {
	const manager = editorManager;
	if (activeSession) await activeSession.stop();
	if (activeStage) await syncStage({ discard: true });
	const file = manager?.activeFile;
	if (!file || file.type !== "editor" || !file.uri) {
		throw new Error("Open a saved source file before running it.");
	}
	mountPanel();
	output.textContent = "";
	await file.save();
	const project = projectFor(file);
	currentProjectKey = project.key;
	const settings = loadSettings(project.key);
	const target = await resolveTarget(file, project);
	currentWorkingDirectory = target.cwd;
	const suggested = getSuggestedRunCommand(target.filePath);
	const projectCommand = await getProjectCommand(target.cwd);
	const automaticCommand = projectCommand || suggested;
	const command = (
		settings.customCommand
			? settings.command
			: commandInput.value.trim() && commandInput.dataset.custom === "true"
				? commandInput.value
				: automaticCommand || ""
	).trim();
	let cwd = (cwdInput.value || settings.workingDirectory || target.cwd).trim();
	if (target.staged && cwd.includes("/.acode-runner/")) cwd = target.cwd;
	cwdInput.value = cwd;
	if (!command) {
		commandInput.value = "";
		throw new Error(
			"No automatic command is available for this file. Enter a command and save it.",
		);
	}
	commandInput.value = command;
	if (
		settings.customCommand ||
		commandInput.dataset.custom === "true" ||
		cwdInput.dataset.changed === "true"
	)
		saveSettings();

	const fullCommand = `cd ${quoteRunShellArgument(cwd)} && ${command}`;
	lastCommand = fullCommand;
	activeSession ||= createSession();
	await activeSession.run(fullCommand, { alpine: true });
}

function createSession() {
	let id = null;
	return {
		async run(command, options) {
			await this.stop();
			const stageForRun = activeStage;
			setStatus("Starting…");
			id = await Executor.start(
				command,
				(type, data) => {
				if (type === "exit") {
					setStatus(data === "0" ? "Finished" : `Exited (${data})`);
					id = null;
					if (stageForRun) {
						externalFs.syncTerminalStage(stageForRun.id)
							.then(() => externalFs.discardTerminalStage(stageForRun.id))
							.then(() => {
								if (activeStage?.id === stageForRun.id) activeStage = null;
								appendOutput(
								"stdout",
								"\\nSAF project changes synchronized.\\n",
							);
							})
							.catch((error) => {
								appendOutput(
									"stderr",
									`\\n[Sync] ${error?.message || error}\\n`,
								);
								setStatus("Sync failed");
							});
					}
				} else appendOutput(type, data);
			},
				options.alpine,
			);
			setStatus("Running");
		},
		async stop() {
			if (!id) return;
			const processId = id;
			id = null;
			await Executor.stop(processId);
			setStatus("Stopped");
		},
	};
}

async function stopRun() {
	await activeSession?.stop();
}

async function restartRun() {
	if (!lastCommand) throw new Error("There is no previous run to restart.");
	await runActiveFile();
}

async function syncStage({ discard = false } = {}) {
	if (!activeStage) {
		appendOutput("stdout", "\nNo staged SAF workspace needs syncing.\n");
		return;
	}
	const stage = activeStage;
	await externalFs.syncTerminalStage(stage.id);
	appendOutput("stdout", "\nSAF project changes synchronized.\n");
	if (discard) {
		await externalFs.discardTerminalStage(stage.id);
		if (activeStage?.id === stage.id) activeStage = null;
	}
}

export function showRunPanel() {
	mountPanel();
	const file = editorManager?.activeFile;
	if (!file || file.type !== "editor")
		throw new Error("Select a source file first.");
	const project = projectFor(file);
	currentProjectKey = project.key;
	const saved = loadSettings(project.key);
	commandInput.value = saved.customCommand ? saved.command || "" : "";
	commandInput.dataset.custom = saved.customCommand ? "true" : "false";
	cwdInput.value = saved.workingDirectory || "";
	cwdInput.dataset.changed = "false";
	setStatus("Ready");
	if (!commandInput.value && file.uri) {
		resolveTerminalPath(file.uri)
			.then((path) => {
				if (!commandInput.value)
					commandInput.value = getSuggestedRunCommand(path) || "";
			})
			.catch(() => {});
	}
}

export default showRunPanel;
