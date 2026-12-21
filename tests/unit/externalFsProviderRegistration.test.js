import { expect, it } from "vitest";
import fsOperation, { hasProvider } from "fileSystem";

it("registers the Android document-provider filesystem", () => {
	const uri =
		"content://com.android.externalstorage.documents/tree/primary%3A";

	expect(hasProvider(uri)).toBe(true);
	expect(fsOperation(uri)).toBeDefined();
});
