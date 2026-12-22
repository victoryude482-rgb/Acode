import externalFs from "fileSystem/externalFs";
import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

it("recognizes Android document-provider URLs", () => {
	const uri = "content://com.android.externalstorage.documents/tree/primary%3A";

	expect(externalFs.test(uri)).toBe(true);
});

it("registers the Android document-provider filesystem", () => {
	const registry = readFileSync(
		new URL("../../src/fileSystem/index.js", import.meta.url),
		"utf8",
	);

	expect(registry).toContain("fsOperation.extend(externalFs.test");
});
