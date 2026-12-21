import items from "components/quickTools/items";
import { expect, it } from "vitest";

it("keeps Run at the appended stable quick-tools index", () => {
	expect(items[49]).toMatchObject({
		id: "run",
		action: "run",
		value: "run",
	});
	expect(items.findIndex((item) => item.action === "run")).toBe(49);
});
