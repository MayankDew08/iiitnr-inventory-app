import type { DemoStateRow } from './reset.js';
import { resetDemoData } from './reset.js';

interface DemoLogger {
  info: (objOrMessage: object | string, message?: string) => void;
  error: (obj: object, message: string) => void;
}

const MIN_DELAY_MS = 1_000;

export function startDemoResetScheduler(log: DemoLogger, initialState: DemoStateRow): () => void {
  let stopped = false;
  let timer: ReturnType<typeof setTimeout> | undefined;

  const schedule = (nextResetAt: string) => {
    if (stopped) return;
    const delay = Math.max(MIN_DELAY_MS, new Date(nextResetAt).getTime() - Date.now());
    timer = setTimeout(run, delay);
    timer.unref?.();
  };

  const run = async () => {
    if (stopped) return;
    try {
      const state = await resetDemoData();
      schedule(state.nextResetAt);
    } catch (err) {
      log.error({ err }, 'Demo reset failed; retrying in one hour');
      timer = setTimeout(run, 60 * 60 * 1000);
      timer.unref?.();
    }
  };

  log.info({ nextResetAt: initialState.nextResetAt }, 'Demo reset scheduler started');
  schedule(initialState.nextResetAt);

  return () => {
    stopped = true;
    if (timer) clearTimeout(timer);
  };
}
