import { createApp } from "vue";
import { createPinia } from "pinia";
import App from "./App.vue";
import { createAppRouter } from "./router";
import "./style.css";

/**
 * Main application bootstrap initializing Vue 3, Pinia auth store, and the role-guarded router.
 */
const app = createApp(App);
const pinia = createPinia();
const router = createAppRouter();

app.use(pinia);
app.use(router);

app.mount("#app");
