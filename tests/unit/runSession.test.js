import { describe, expect, it, vi } from "vitest";
import { createRunSession } from "../../src/lib/run/runSession.js";

describe("createRunSession", () => {
  it("starts a command in the requested working directory", async () => {
    const executor = {
      start: vi.fn().mockResolvedValue("process-1"),
      isRunning: vi.fn().mockResolvedValue(false),
      stop: vi.fn().mockResolvedValue("OK"),
    };
    const session = createRunSession({
      command: "python3 main.py",
      workingDirectory: "/storage/My Project",
      executor,
    });

    await expect(session.start()).resolves.toBe("process-1");
    expect(executor.start).toHaveBeenCalledWith(
      "cd '/storage/My Project' && python3 main.py",
      expect.any(Function),
      false,
    );
  });

  it("forwards output only while the current run is active", async () => {
    let output;
    let listener;
    const executor = {
      start: vi.fn(async (_command, callback) => {
        listener = callback;
        return "process-1";
      }),
      isRunning: vi.fn().mockResolvedValue(true),
      stop: vi.fn().mockResolvedValue("OK"),
    };
    const session = createRunSession({
      command: "node app.js",
      workingDirectory: "/project",
      executor,
      onOutput: (...args) => { output = args; },
    });

    await session.start();
    listener("stdout", "hello");
    expect(output).toEqual(["stdout", "hello"]);
    await session.stop();
    listener("stdout", "late output");
    expect(output).toEqual(["stdout", "hello"]);
  });

  it("stops and restarts the managed process", async () => {
    const executor = {
      start: vi.fn().mockResolvedValueOnce("process-1").mockResolvedValueOnce("process-2"),
      isRunning: vi.fn().mockResolvedValue(true),
      stop: vi.fn().mockResolvedValue("OK"),
    };
    const session = createRunSession({
      command: "node app.js",
      workingDirectory: "/project",
      executor,
    });

    await session.start();
    await expect(session.restart()).resolves.toBe("process-2");
    expect(executor.stop).toHaveBeenCalledWith("process-1");
    expect(session.processId).toBe("process-2");
  });

  it("requires a command and an absolute working directory", () => {
    expect(() => createRunSession({ command: "", workingDirectory: "/project" })).toThrow("A run command is required");
    expect(() => createRunSession({ command: "node app.js", workingDirectory: "project" })).toThrow("A valid absolute working directory is required");
  });
});
