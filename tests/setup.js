import { Storage } from "happy-dom";

// The native app injects Bridge before loading the editor. Unit tests run in
// Node, so provide the smallest inert bridge unless a test supplies its own.
if (typeof globalThis.Bridge === "undefined") {
	globalThis.Bridge = { exec() {} };
}
if (typeof window !== "undefined" && typeof window.Bridge === "undefined") {
	window.Bridge = globalThis.Bridge;
}

// Node 25+ defines localStorage/sessionStorage globally but leaves them
// undefined without --localstorage-file, which stops Vitest from installing
// happy-dom's implementations on the global object.
if (typeof window !== "undefined") {
	for (const key of ["localStorage", "sessionStorage"]) {
		Object.defineProperty(globalThis, key, {
			value: new Storage(),
			configurable: true,
		});
	}
}
