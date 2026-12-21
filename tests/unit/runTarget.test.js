import { describe, expect, it } from "vitest";
import {
	getSuggestedRunCommand,
	resolveDirectTerminalPath,
} from "../../src/lib/runTarget";

describe("editor run target", () => {
	it("resolves a real file URI to the same shared filesystem path", () => {
		expect(
			resolveDirectTerminalPath(
				"file:///storage/emulated/0/Projects/demo%20app/main.py",
			),
		).toBe("/storage/emulated/0/Projects/demo app/main.py");
	});

	it("rejects SAF document URIs instead of treating provider IDs as paths", () => {
		expect(() =>
			resolveDirectTerminalPath(
				"content://com.android.externalstorage.documents/tree/primary%3AProjects/document/primary%3AProjects%2Fmain.py",
			),
		).toThrowError(
			expect.objectContaining({ code: "RUN_PATH_NOT_DIRECTLY_ACCESSIBLE" }),
		);
	});

	it("suggests a Python command using a safely quoted path", () => {
		expect(
			getSuggestedRunCommand("/storage/emulated/0/My Projects/main.py"),
		).toBe("python3 '/storage/emulated/0/My Projects/main.py'");
	});

	it("escapes shell metacharacters in file names", () => {
		expect(getSuggestedRunCommand("/tmp/a'b.py")).toBe(
			"python3 '/tmp/a'\\''b.py'",
		);
	});

	it("does not guess a command for unsupported file types", () => {
		expect(getSuggestedRunCommand("/tmp/notes.txt")).toBeNull();
	});
});
