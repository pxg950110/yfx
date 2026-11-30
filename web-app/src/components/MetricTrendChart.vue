<script setup lang="ts">
import { computed } from "vue";

export interface TrendRecord {
  measuredAt: string;
  valueNum: number;
  unit?: string;
  metricCode?: string;
}

const props = withDefaults(
  defineProps<{
    records?: TrendRecord[];
    normalMin?: number | null;
    normalMax?: number | null;
    metricName?: string;
    unit?: string;
    width?: number;
    height?: number;
  }>(),
  {
    records: () => [],
    normalMin: null,
    normalMax: null,
    metricName: "指标趋势",
    unit: "",
    width: 500,
    height: 200,
  }
);

const padding = { top: 25, right: 30, bottom: 35, left: 55 };
const plotWidth = computed(() => props.width - padding.left - padding.right);
const plotHeight = computed(() => props.height - padding.top - padding.bottom);

// Sort records chronologically
const sortedRecords = computed(() => {
  return [...props.records].sort(
    (a, b) => new Date(a.measuredAt).getTime() - new Date(b.measuredAt).getTime()
  );
});

// Calculate Y-axis domain
const yDomain = computed(() => {
  const vals: number[] = sortedRecords.value.map((r) => r.valueNum);
  if (props.normalMin !== null && props.normalMin !== undefined) vals.push(props.normalMin);
  if (props.normalMax !== null && props.normalMax !== undefined) vals.push(props.normalMax);

  if (vals.length === 0) {
    return { min: 0, max: 10 };
  }
  let min = Math.min(...vals);
  let max = Math.max(...vals);

  if (min === max) {
    min = min - 1;
    max = max + 1;
  } else {
    const pad = (max - min) * 0.15;
    min = min - pad;
    max = max + pad;
  }
  return { min, max };
});

function getY(val: number): number {
  const { min, max } = yDomain.value;
  if (max === min) return padding.top + plotHeight.value / 2;
  const ratio = (val - min) / (max - min);
  return padding.top + plotHeight.value * (1 - ratio);
}

function getX(index: number, total: number): number {
  if (total <= 1) {
    return padding.left + plotWidth.value / 2;
  }
  return padding.left + (index / (total - 1)) * plotWidth.value;
}

const targetBand = computed(() => {
  if (
    props.normalMin === null ||
    props.normalMin === undefined ||
    props.normalMax === null ||
    props.normalMax === undefined
  ) {
    return null;
  }
  const yTop = getY(props.normalMax);
  const yBottom = getY(props.normalMin);
  return {
    x: padding.left,
    y: Math.min(yTop, yBottom),
    width: plotWidth.value,
    height: Math.max(Math.abs(yBottom - yTop), 2),
  };
});

const points = computed(() => {
  const total = sortedRecords.value.length;
  return sortedRecords.value.map((r, i) => {
    return {
      x: getX(i, total),
      y: getY(r.valueNum),
      record: r,
    };
  });
});

const polylinePoints = computed(() => {
  return points.value.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(" ");
});

const yTicks = computed(() => {
  const { min, max } = yDomain.value;
  const step = (max - min) / 4;
  return [0, 1, 2, 3, 4].map((i) => {
    const val = min + step * i;
    return {
      val: val.toFixed(1),
      y: getY(val),
    };
  });
});

const visibleDateIndices = computed(() => {
  const total = points.value.length;
  if (total <= 10) {
    return new Set(Array.from({ length: total }, (_, i) => i));
  }
  const count = 8;
  const set = new Set<number>();
  for (let i = 0; i < count; i++) {
    const idx = Math.round((i * (total - 1)) / (count - 1));
    set.add(idx);
  }
  return set;
});

const showValueLabels = computed(() => points.value.length <= 12);

function formatDate(dateStr: string): string {
  try {
    const d = new Date(dateStr);
    if (isNaN(d.getTime())) return dateStr;
    const m = String(d.getMonth() + 1).padStart(2, "0");
    const day = String(d.getDate()).padStart(2, "0");
    return `${m}-${day}`;
  } catch {
    return dateStr;
  }
}
</script>

<template>
  <div class="metric-trend-card">
    <div class="chart-header">
      <div class="chart-title-group">
        <span class="chart-title">{{ metricName }}</span>
        <span v-if="unit" class="chart-unit">({{ unit }})</span>
      </div>
      <div v-if="normalMin !== null && normalMax !== null" class="target-legend">
        <span class="legend-color-box"></span>
        <span class="legend-text">目标区间: {{ normalMin }} ~ {{ normalMax }} {{ unit }}</span>
      </div>
    </div>

    <div v-if="records.length === 0" class="chart-empty">
      <span>暂无趋势监测数据</span>
    </div>

    <div v-else class="chart-container">
      <svg
        :viewBox="`0 0 ${width} ${height}`"
        class="trend-svg"
        preserveAspectRatio="xMidYMid meet"
      >
        <!-- Target Range Band -->
        <g v-if="targetBand">
          <rect
            class="target-band"
            :x="targetBand.x"
            :y="targetBand.y"
            :width="targetBand.width"
            :height="targetBand.height"
            fill="rgba(16, 185, 129, 0.12)"
            stroke="rgba(16, 185, 129, 0.3)"
            stroke-dasharray="3,3"
          />
        </g>

        <!-- Grid Lines & Y Axis Ticks -->
        <g class="grid-lines">
          <line
            v-for="tick in yTicks"
            :key="tick.val"
            :x1="padding.left"
            :y1="tick.y"
            :x2="width - padding.right"
            :y2="tick.y"
            stroke="var(--border)"
            stroke-width="1"
            stroke-dasharray="2,2"
          />
          <text
            v-for="tick in yTicks"
            :key="'text-' + tick.val"
            :x="padding.left - 8"
            :y="tick.y + 4"
            text-anchor="end"
            font-size="10"
            fill="var(--text-muted)"
          >
            {{ tick.val }}
          </text>
        </g>

        <!-- Trend Polyline -->
        <polyline
          v-if="records.length > 1"
          class="trend-line"
          :points="polylinePoints"
          fill="none"
          stroke="var(--primary)"
          stroke-width="2.5"
          stroke-linecap="round"
          stroke-linejoin="round"
        />

        <!-- Data Points -->
        <g class="trend-points">
          <g v-for="(p, index) in points" :key="index">
            <circle
              :cx="p.x"
              :cy="p.y"
              r="4.5"
              fill="var(--surface)"
              stroke="var(--primary)"
              stroke-width="2.5"
            >
              <title>{{ p.record.measuredAt }}: {{ p.record.valueNum }} {{ unit }}</title>
            </circle>
            <!-- Date label for bottom -->
            <text
              v-if="visibleDateIndices.has(index)"
              class="date-label"
              :x="p.x"
              :y="height - 10"
              text-anchor="middle"
              font-size="10"
              fill="var(--text-muted)"
            >
              {{ formatDate(p.record.measuredAt) }}
            </text>
            <!-- Value label above point -->
            <text
              v-if="showValueLabels"
              class="value-label"
              :x="p.x"
              :y="p.y - 8"
              text-anchor="middle"
              font-size="11"
              font-weight="600"
              fill="var(--text)"
            >
              {{ p.record.valueNum }}
            </text>
          </g>
        </g>
      </svg>
    </div>
  </div>
</template>

<style scoped>
.metric-trend-card {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.chart-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.chart-title-group {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.chart-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
}

.chart-unit {
  font-size: 12px;
  color: var(--text-muted);
}

.target-legend {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-muted);
}

.legend-color-box {
  width: 12px;
  height: 12px;
  background: rgba(16, 185, 129, 0.2);
  border: 1px dashed var(--success);
  border-radius: 2px;
}

.chart-empty {
  height: 180px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-muted);
  font-size: 13px;
  background: var(--bg);
  border-radius: var(--radius-sm);
  border: 1px dashed var(--border);
}

.chart-container {
  width: 100%;
}

.trend-svg {
  width: 100%;
  height: auto;
  display: block;
}
</style>
