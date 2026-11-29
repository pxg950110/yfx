import { createApp } from "vue";
import { createPinia } from "pinia";
import ElementPlus from "element-plus";
import "element-plus/dist/index.css";
import App from "./App.vue";
import { createAppRouter } from "./router";
import "./style.css";

/**
 * Main application bootstrap initializing Vue 3, Pinia auth store, Element Plus, and the role-guarded router.
 */
const app = createApp(App);
const pinia = createPinia();
const router = createAppRouter();

app.use(pinia);
app.use(router);
app.use(ElementPlus);

app.mount("#app");
