// Worker entry used by wrangler (main: ./dist/_worker.js). This file is
// copied from public/ into dist/ by the client build, which makes the
// cloudflare-pages adapter skip generating its default stub.
import { fetch } from '../server/entry.cloudflare-pages';
export default { fetch };
