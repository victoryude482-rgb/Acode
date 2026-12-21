import externalFs from "fileSystem/externalFs";
import { describe, expect, it, vi } from "vitest";
import {
	getSuggestedRunCommand,
	resolveDirectTerminalPath,
	resolveTerminalPath,
} from "../../src/lib/runTarget";

vi.mock("fileSystem/externalFs", () => ({
	default: { getTerminalPath: vi.fn() },
}));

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

	it("resolves supported SAF documents through the native shared-path bridge", async () => {
		const uri =
			"content://com.android.externalstorage.documents/tree/primary%3AProjects/document/primary%3AProjects%2Fmain.py";
		externalFs.getTerminalPath.mockResolvedValue(
			"/storage/emulated/0/Projects/main.py",
		);

		await expect(resolveTerminalPath(uri)).resolves.toBe(
			"/storage/emulated/0/Projects/main.py",
		);
		expect(externalFs.getTerminalPath).toHaveBeenCalledWith(uri);
	});

	it("rejects SAF providers that cannot prove a shared terminal path", async () => {
		externalFs.getTerminalPath.mockRejectedValue(
			new Error("Unsupported document provider"),
		);

		await expect(
			resolveTerminalPath("content://example.provider/document/123"),
		).rejects.toMatchObject({
			code: "RUN_PATH_NOT_DIRECTLY_ACCESSIBLE",
			message: "Unsupported document provider",
		});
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
