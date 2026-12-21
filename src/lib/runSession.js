import Executor from "native/terminal/Executor";

/**
 * Owns one long-running terminal process for an editor Run panel.
 * A session never stops processes that it did not start.
 *
 * @param {object} options
 * @param {typeof Executor} [options.executor]
 * @param {(type:string, data:string)=>void} [options.onOutput]
 * @param {(state:string, detail?:object)=>void} [options.onState]
 */
export function createRunSession({
	executor = Executor,
	onOutput = () => {},
	onState = () => {},
} = {}) {
	let processId = null;
	let generation = 0;
	let lastCommand = null;
	let lastAlpine = false;
	let state = "idle";

	function updateState(nextState, detail) {
		state = nextState;
		onState(nextState, detail);
	}

	async function stop() {
		const id = processId;
		generation++;
		processId = null;
		if (!id) {
			if (state === "starting" || state === "running") updateState("stopped");
			return;
		}

		try {
			await executor.stop(id);
			updateState("stopped");
		} catch (error) {
			updateState("error", { error });
			throw error;
		}
	}

	async function run(command, { alpine = false } = {}) {
		if (typeof command !== "string" || !command.trim()) {
			throw new Error("A run command is required.");
		}

		await stop();
		const runGeneration = ++generation;
		lastCommand = command.trim();
		lastAlpine = !!alpine;
		updateState("starting");

		try {
			const id = await executor.start(
				lastCommand,
				(type, data) => {
					if (runGeneration !== generation) return;
					if (type === "exit") {
						processId = null;
						updateState(data === "0" ? "exited" : "failed", {
							exitCode: data,
						});
						return;
					}
					onOutput(type, data);
				},
				lastAlpine,
			);

			if (runGeneration !== generation) {
				await executor.stop(id);
				return null;
			}

			processId = id;
			updateState("running", { processId: id, command: lastCommand });
			return id;
		} catch (error) {
			if (runGeneration === generation) updateState("error", { error });
			throw error;
		}
	}

	async function restart() {
		if (!lastCommand) throw new Error("There is no previous run command.");
		return run(lastCommand, { alpine: lastAlpine });
	}

	return {
		run,
		stop,
		restart,
		get state() {
			return state;
		},
		get processId() {
			return processId;
		},
		get command() {
			return lastCommand;
		},
	};
}

export default createRunSession;
