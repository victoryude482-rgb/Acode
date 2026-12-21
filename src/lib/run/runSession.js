import Executor from "native/terminal/Executor";
import { quotePosixShellArg } from "utils/shell";

/** A managed, language-agnostic process running in Acode's existing executor. */
export function createRunSession({
  command,
  workingDirectory,
  alpine = false,
  executor = Executor,
  onOutput = () => {},
}) {
  if (typeof command !== "string" || !command.trim()) {
    throw new Error("A run command is required");
  }
  if (typeof workingDirectory !== "string" || !workingDirectory.startsWith("/")) {
    throw new Error("A valid absolute working directory is required");
  }

  const shellCommand = `cd ${quotePosixShellArg(workingDirectory)} && ${command}`;
  let processId = null;
  let generation = 0;

  return {
    get processId() {
      return processId;
    },
    get command() {
      return shellCommand;
    },
    async start() {
      if (processId && (await executor.isRunning(processId))) {
        throw new Error("This run session is already running");
      }

      processId = null;
      const currentGeneration = ++generation;
      const id = await executor.start(
        shellCommand,
        (type, data) => {
          if (currentGeneration === generation) onOutput(type, data);
        },
        alpine,
      );
      if (currentGeneration !== generation) {
        await executor.stop(id).catch(() => {});
        return null;
      }
      processId = id;
      return id;
    },
    async stop() {
      const id = processId;
      if (!id) return false;
      generation++;
      processId = null;
      if (await executor.isRunning(id)) await executor.stop(id);
      return true;
    },
    async restart() {
      await this.stop();
      return this.start();
    },
    async isRunning() {
      return processId ? executor.isRunning(processId) : false;
    },
  };
}
