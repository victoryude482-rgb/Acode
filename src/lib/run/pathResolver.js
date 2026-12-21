/**
 * Resolve an editor URI to a path that the native terminal can execute.
 * SAF/content URIs are deliberately not converted to guessed filesystem paths:
 * they need the managed workspace bridge before they can be run safely.
 */
export function resolveRunLocation(fileUri, projectRootUri) {
  if (typeof fileUri !== "string" || !fileUri.trim()) {
    return { status: "unsupported", reason: "missing-file" };
  }

  const file = parseUri(fileUri);
  if (!file) return { status: "unsupported", reason: "invalid-uri" };

  if (file.protocol === "content:") {
    return {
      status: "bridge-required",
      reason: "saf-uri",
      fileUri,
      projectRootUri: projectRootUri || null,
    };
  }

  if (file.protocol === "ftp:" || file.protocol === "sftp:") {
    return { status: "unsupported", reason: "remote-provider", fileUri };
  }

  if (file.protocol !== "file:" && file.protocol !== "alpine:") {
    return { status: "unsupported", reason: "unsupported-provider", fileUri };
  }

  if (
    file.protocol === "file:" &&
    file.hostname &&
    file.hostname !== "localhost"
  ) {
    return { status: "unsupported", reason: "unsupported-file-host", fileUri };
  }

  const filePath = normalizeAbsolutePath(file.pathname);
  if (!filePath || filePath === "/") {
    return { status: "unsupported", reason: "invalid-file-path", fileUri };
  }

  const project = projectRootUri ? parseUri(projectRootUri) : null;
  const sameProvider =
    project &&
    project.protocol === file.protocol &&
    (file.protocol !== "alpine:" || project.hostname === file.hostname);
  const projectPath = sameProvider
    ? normalizeAbsolutePath(project.pathname)
    : null;
  const workingDirectory = projectPath || dirname(filePath);

  if (!workingDirectory) {
    return {
      status: "unsupported",
      reason: "invalid-working-directory",
      fileUri,
    };
  }

  return {
    status: "ready",
    source: "direct",
    filePath,
    workingDirectory,
  };
}

function parseUri(value) {
  try {
    const url = new URL(value);
    const pathname = url.pathname
      .split("/")
      .map((segment) => decodeURIComponent(segment))
      .join("/");
    return { protocol: url.protocol, hostname: url.hostname, pathname };
  } catch (_) {
    return null;
  }
}

function normalizeAbsolutePath(value) {
  if (typeof value !== "string" || !value.startsWith("/")) return null;

  const segments = [];
  for (const segment of value.split("/")) {
    if (!segment || segment === ".") continue;
    if (segment === "..") {
      if (!segments.length) return null;
      segments.pop();
      continue;
    }
    segments.push(segment);
  }

  return `/${segments.join("/")}`;
}

function dirname(path) {
  const index = path.lastIndexOf("/");
  return index <= 0 ? "/" : path.slice(0, index);
}
