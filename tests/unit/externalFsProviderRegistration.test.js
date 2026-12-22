import { Window } from "happy-dom";
import { beforeAll, expect, it } from "vitest";

let fsOperation;
let hasProvider;

beforeAll(async () => {
	// Importing the full filesystem registry loads UI dependencies. Create the
	// browser globals first, then import it so html-tag-js can initialize.
	const browserWindow = new Window();
	globalThis.window = browserWindow;
	globalThis.document = browserWindow.document;
	globalThis.navigator = browserWindow.navigator;

	({ default: fsOperation, hasProvider } = await import("fileSystem"));
});

it("registers the Android document-provider filesystem", () => {
	const uri = "content://com.android.externalstorage.documents/tree/primary%3A";

	expect(hasProvider(uri)).toBe(true);
	expect(fsOperation(uri)).toBeDefined();
});
