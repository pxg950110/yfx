/**
 * 统一 HTTP 客户端封装与异常处理模块。
 */

export class ApiError extends Error {
  readonly status: number;
  readonly statusText: string;
  readonly data?: any;

  constructor(status: number, statusText: string, message: string, data?: any) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.statusText = statusText;
    this.data = data;
    Object.setPrototypeOf(this, ApiError.prototype);
  }
}

export interface ErrorDetailResult {
  errorDetail: string;
  errorData: any;
}

/**
 * 从 HTTP Response 中统一提取错误详情与反序列化后的 errorData。
 */
export async function readErrorDetail(response: Response): Promise<ErrorDetailResult> {
  let rawText = "";
  let errorData: any = null;
  try {
    if (typeof response.text === "function") {
      rawText = await response.text();
    } else if (typeof response.json === "function") {
      errorData = await response.json();
    }
  } catch {
    rawText = "";
  }
  let errorDetail = rawText || response.statusText || `HTTP ${response.status}`;
  if (rawText) {
    try {
      errorData = JSON.parse(rawText);
    } catch {
      // 非 JSON 格式，保留原始文本作为 errorDetail
    }
  }
  if (typeof errorData === "string") {
    errorDetail = errorData;
  } else if (errorData && typeof errorData === "object") {
    errorDetail =
      errorData.detail ||
      errorData.error ||
      errorData.message ||
      JSON.stringify(errorData);
  }
  return { errorDetail, errorData };
}

export interface RequestOptions extends Omit<RequestInit, "body"> {
  params?: Record<string, any>;
  headers?: Record<string, string>;
  body?: any;
}

export async function request<T = any>(url: string, options?: RequestOptions): Promise<T> {
  let fullUrl = url;
  if (options?.params) {
    const searchParams = new URLSearchParams();
    for (const [key, value] of Object.entries(options.params)) {
      if (value !== undefined && value !== null) {
        searchParams.append(key, String(value));
      }
    }
    const queryString = searchParams.toString();
    if (queryString) {
      fullUrl += (fullUrl.includes("?") ? "&" : "?") + queryString;
    }
  }

  const headers: Record<string, string> = {
    ...(options?.headers || {}),
  };

  let body: BodyInit | undefined = undefined;
  if (options?.body !== undefined && options.body !== null) {
    if (typeof FormData !== "undefined" && options.body instanceof FormData) {
      body = options.body;
      delete headers["Content-Type"];
      delete headers["content-type"];
    } else if (
      typeof options.body === "string" ||
      (typeof Blob !== "undefined" && options.body instanceof Blob) ||
      (typeof ArrayBuffer !== "undefined" && options.body instanceof ArrayBuffer)
    ) {
      body = options.body;
    } else {
      headers["Content-Type"] = "application/json";
      body = JSON.stringify(options.body);
    }
  }

  const response = await fetch(fullUrl, {
    ...options,
    headers,
    body,
  });

  if (!response.ok) {
    const { errorDetail, errorData } = await readErrorDetail(response);
    throw new ApiError(response.status, response.statusText || "", errorDetail, errorData);
  }

  if (response.status === 204) {
    return undefined as unknown as T;
  }

  if (typeof response.json === "function") {
    try {
      return (await response.json()) as T;
    } catch {
      if (typeof response.text === "function") {
        return (await response.text()) as unknown as T;
      }
    }
  } else if (typeof response.text === "function") {
    return (await response.text()) as unknown as T;
  }

  return undefined as unknown as T;
}

export const http = {
  get<T = any>(url: string, options?: RequestOptions): Promise<T> {
    return request<T>(url, { ...options, method: "GET" });
  },
  post<T = any>(url: string, body?: any, options?: RequestOptions): Promise<T> {
    return request<T>(url, { ...options, method: "POST", body });
  },
  put<T = any>(url: string, body?: any, options?: RequestOptions): Promise<T> {
    return request<T>(url, { ...options, method: "PUT", body });
  },
  patch<T = any>(url: string, body?: any, options?: RequestOptions): Promise<T> {
    return request<T>(url, { ...options, method: "PATCH", body });
  },
  delete<T = any>(url: string, options?: RequestOptions): Promise<T> {
    return request<T>(url, { ...options, method: "DELETE" });
  },
};
