#!/usr/bin/env node
/** The actual process entry point — everything with a side effect lives here so `cli.ts` stays importable from tests. */

import { run } from './cli';

run(process.argv.slice(2))
  .then((code) => {
    process.exitCode = code;
  })
  .catch((err) => {
    process.stderr.write(`Tool error: ${err instanceof Error ? err.message : String(err)}\n`);
    process.exitCode = 2;
  });
