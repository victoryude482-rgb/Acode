import { describe, expect, it } from "vitest";
import { resolveRunLocation } from "../../src/lib/run/pathResolver.js";

describe("resolveRunLocation", () => {
  it("uses the opened project root as the working directory", () => {
    expect(
      resolveRunLocation(
        "file:///storage/emulated/0/Projects/demo/src/main.py",
        "file:///storage/emulated/0/Projects/demo/",
      ),
    ).toEqual({
      status: "ready",
      source: "direct",
      filePath: "/storage/emulated/0/Projects/demo/src/main.py",
      workingDirectory: "/storage/emulated/0/Projects/demo",
    });
  });

  it("uses the active file directory when no project root is open", () => {
    expect(
      resolveRunLocation("file:///storage/emulated/0/demo/main.js"),
    ).toMatchObject({
      status: "ready",
      workingDirectory: "/storage/emulated/0/demo",
    });
  });

  it("decodes encoded file names", () => {
    expect(
      resolveRunLocation("file:///storage/emulated/0/My%20Project/main.js"),
    ).toMatchObject({
      status: "ready",
      filePath: "/storage/emulated/0/My Project/main.js",
    });
  });

  it("requires a bridge for SAF content URIs instead of guessing a path", () => {
    expect(
      resolveRunLocation(
        "content://com.android.externalstorage.documents/tree/primary%3AProjects/document/primary%3AProjects%2Fdemo%2Fmain.py",
      ),
    ).toMatchObject({ status: "bridge-required", reason: "saf-uri" });
  });

  it("resolves Alpine guest paths", () => {
    expect(
      resolveRunLocation(
        "alpine://localhost/home/user/project/main.py",
        "alpine://localhost/home/user/project/",
      ),
    ).toMatchObject({
      status: "ready",
      source: "direct",
      filePath: "/home/user/project/main.py",
      workingDirectory: "/home/user/project",
    });
  });

  it("rejects remote and unknown providers explicitly", () => {
    expect(
      resolveRunLocation("sftp://example.com/project/main.py"),
    ).toMatchObject({ status: "unsupported", reason: "remote-provider" });
    expect(
      resolveRunLocation("https://example.com/main.py"),
    ).toMatchObject({ status: "unsupported", reason: "unsupported-provider" });
  });

  it("rejects missing and malformed URIs", () => {
    expect(resolveRunLocation("")).toMatchObject({
      status: "unsupported",
      reason: "missing-file",
    });
    expect(resolveRunLocation("file:///%E0%A4%A")).toMatchObject({
      status: "unsupported",
      reason: "invalid-uri",
    });
  });
});
