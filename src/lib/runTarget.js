import externalFs from "fileSystem/externalFs";

const RUN_COMMANDS = Object.freeze({
	".py": "python3",
	".js": "node",
	".mjs": "node",
	".cjs": "node",
	".sh": "sh",
	".php": "php",
	".rb": "ruby",
	".go": "go run",
	".lua": "lua",
	".pl": "perl",
	".r": "Rscript",
});

/**
 * Resolve only file URLs that identify a real local filesystem path.
 *
 * SAF content/document URIs are intentionally not converted here: their URI
 * path is a provider identifier, not necessarily a path visible to PRoot.
 *
 * @param {string} uri Editor file URI.
 * @returns {string} Absolute path shared with the terminal.
 */
export function resolveDirectTerminalPath(uri) {
	if (typeof uri !== "string" || !uri.trim()) {
		throw new TypeError("A file URI is required to run this file.");
	}

	let parsed;
	try {
		parsed = new URL(uri);
	} catch {
		throw new TypeError("The active file does not have a valid URI.");
	}

	if (
		parsed.protocol !== "file:" ||
		(parsed.hostname && parsed.hostname !== "localhost")
	) {
		throw Object.assign(
			new Error(
				"This file is stored through Android's document provider. Direct terminal access is unavailable until the shared SAF bridge is enabled.",
			),
			{ code: "RUN_PATH_NOT_DIRECTLY_ACCESSIBLE" },
		);
	}

	let path;
	try {
		path = decodeURIComponent(parsed.pathname);
	} catch {
		throw new TypeError("The active file URI contains invalid path encoding.");
	}

	if (!path.startsWith("/") || path.includes("\0")) {
		throw new TypeError(
			"The active file URI does not contain a usable absolute path.",
		);
	}

	return path;
}

/**
 * Resolve a file URI to a path the native terminal can actually access.
 * Android SAF is accepted only when its provider can prove a shared external
 * storage path; arbitrary content providers are rejected.
 *
 * @param {string} uri Editor file URI.
 * @returns {Promise<string>}
 */
export async function resolveTerminalPath(uri) {
	let parsed;
	try {
		parsed = new URL(uri);
	} catch {
		throw new TypeError("The active file does not have a valid URI.");
	}

	if (parsed.protocol === "file:") return resolveDirectTerminalPath(uri);
	if (parsed.protocol !== "content:") return resolveDirectTerminalPath(uri);

	try {
		const path = await externalFs.getTerminalPath(uri);
		if (
			typeof path !== "string" ||
			!path.startsWith("/") ||
			path.includes("\0")
		) {
			throw new Error(
				"Android did not return a usable shared filesystem path.",
			);
		}
		return path;
	} catch (error) {
		throw Object.assign(
			new Error(
				error?.message ||
					"This document provider does not expose a path shared with the terminal.",
			),
			{ code: "RUN_PATH_NOT_DIRECTLY_ACCESSIBLE", cause: error },
		);
	}
}

/**
 * Quote one argument for the POSIX shell used by Acode's terminal.
 * @param {string} value
 * @returns {string}
 */
export function quoteRunShellArgument(value) {
	return "'" + String(value).replace(/'/g, "'\\''") + "'";
}

/**
 * Suggest a command for common installed language runtimes.
 * Unknown extensions return null so callers can request a custom command.
 *
 * @param {string} filePath Absolute terminal-visible file path.
 * @returns {string|null}
 */
export function getSuggestedRunCommand(filePath) {
	if (typeof filePath !== "string" || !filePath.trim()) return null;
	const filename = filePath.split("/").pop() || "";
	const extension = filename.includes(".")
		? `.${filename.split(".").pop().toLowerCase()}`
		: "";
	const runtime = RUN_COMMANDS[extension];
	if (!runtime) return null;
	return `${runtime} ${quoteRunShellArgument(filePath)}`;
}
