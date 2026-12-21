// @vitest-environment happy-dom
import fsOperation, { hasProvider } from "fileSystem";
import { expect, it } from "vitest";

it("registers the Android document-provider filesystem", () => {
	const uri = "content://com.android.externalstorage.documents/tree/primary%3A";

	expect(hasProvider(uri)).toBe(true);
	expect(fsOperation(uri)).toBeDefined();
});
