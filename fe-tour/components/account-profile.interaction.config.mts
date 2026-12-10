import { fileURLToPath } from "node:url";

const config = {
  resolve: { alias: { "@": fileURLToPath(new URL("..", import.meta.url)) } },
  test: {
    include: ["components/account-profile.interaction-check.tsx"],
    setupFiles: [fileURLToPath(new URL("./account-profile.interaction.setup.mjs", import.meta.url))],
  },
};
export default config;
