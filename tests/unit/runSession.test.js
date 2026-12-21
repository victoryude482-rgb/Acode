import { afterEach, describe, expect, it, vi } from "vitest";
import { createRunSession } from "../../src/lib/runSession";

function createExecutor() {
	let nextId = 0;
	const callbacks = new Map();
	return {
		callbacks,
		start: vi.fn(async (command, onData, alpine) => {
			const id = `process-${++nextId}`;
			callbacks.set(id, onData);
			return id;
		}),
		stop: vi.fn(async () => "stopped"),
	};
}

describe("managed editor run session", () => {
	let session;

	afterEach(async () => {
		await session?.stop();
		session = null;
	});

	it("starts a command and forwards streamed output", async () => {
		const executor = createExecutor();
		const onOutput = vi.fn();
		const onState = vi.fn();
		session = createRunSession({ executor, onOutput, onState });

		await session.run("python3 main.py");

		expect(executor.start).toHaveBeenCalledWith(
			"python3 main.py",
			expect.any(Function),
			false,
		);
		executor.callbacks.get("process-1")("stdout", "hello");
		expect(onOutput).toHaveBeenCalledWith("stdout", "hello");
		expect(session.state).toBe("running");
	});

	it("stops only the process owned by this run session", async () => {
		const executor = createExecutor();
		session = createRunSession({ executor });

		await session.run("node app.js");
		await session.stop();

		expect(executor.stop).toHaveBeenCalledExactlyOnceWith("process-1");
		expect(session.state).toBe("stopped");
	});

	it("stops the previous process before starting a replacement command", async () => {
		const executor = createExecutor();
		session = createRunSession({ executor });

		await session.run("node first.js");
		await session.run("node second.js");

		expect(executor.stop).toHaveBeenCalledExactlyOnceWith("process-1");
		expect(executor.start).toHaveBeenCalledTimes(2);
		expect(session.state).toBe("running");
	});

	it("does not start an empty command", async () => {
		const executor = createExecutor();
		session = createRunSession({ executor });

		await expect(session.run("  ")).rejects.toThrow(
			"A run command is required.",
		);
		expect(executor.start).not.toHaveBeenCalled();
	});
});
