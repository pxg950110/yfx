<script setup lang="ts">
import { RouterView } from "vue-router";
</script>

<template>
  <div id="app-root">
    <RouterView />
  </div>
</template>

<style scoped>
#app-root {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
</style>
