import { createRequire } from "node:module";
import { join } from "node:path";

// Set PROFILE_TEST_DEPS to a temporary directory with jsdom installed.
const loadDependency = createRequire(join(process.env.PROFILE_TEST_DEPS, "package.json"));
const { JSDOM } = loadDependency("jsdom");
const dom = new JSDOM("<!doctype html><html><body></body></html>", { url: "http://localhost/" });
for (const key of ["window", "document", "navigator", "HTMLElement", "HTMLInputElement", "Event", "FocusEvent", "Node"]) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true, writable: true });
}
globalThis.IS_REACT_ACT_ENVIRONMENT = true;
