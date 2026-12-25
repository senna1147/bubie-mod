// The script engine has a console; the typings for the game do not declare it.
declare const console: { log(...args: unknown[]): void; warn(...args: unknown[]): void; error(...args: unknown[]): void };
// Set by the tests only: told about every error that util.safe() swallows.
declare var __bubieTestHook: ((err: unknown) => void) | undefined;
