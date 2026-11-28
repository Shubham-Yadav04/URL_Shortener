import axios, {
  AxiosError,
  InternalAxiosRequestConfig,
} from "axios";

const configuredBackendUrl = process.env.NEXT_PUBLIC_BACKEND_URL || "http://localhost:8080";

export const BACKEND_URL = configuredBackendUrl.replace(/\/+$/, "");

type CsrfResponse = {
  token: string;
  headerName: string;
};

type RetryConfig = InternalAxiosRequestConfig & {
  authRetry?: boolean;
  csrfRetry?: boolean;
};

export const api = axios.create({
  baseURL: BACKEND_URL,
  withCredentials: true,
});

let csrfToken: CsrfResponse | null = null;
let csrfRequest: Promise<CsrfResponse> | null = null;
let refreshRequest: Promise<void> | null = null;

const getCsrfToken = async () => {
  if (csrfToken) {
    return csrfToken;
  }
  if (!csrfRequest) {
    csrfRequest = axios
      .get<CsrfResponse>(`${BACKEND_URL}/user/csrf`, { withCredentials: true })
      .then(({ data }) => {
        csrfToken = data;
        return data;
      })
      .finally(() => {
        csrfRequest = null;
      });
  }
  return csrfRequest;
};

api.interceptors.request.use(async (config) => {
  const method = config.method?.toUpperCase();
  if (method && !["GET", "HEAD", "OPTIONS", "TRACE"].includes(method)) {
    const token = await getCsrfToken();
    config.headers.set(token.headerName, token.token);
  }
  return config;
});

api.interceptors.response.use(
  (response) => {
    const url = response.config.url ?? "";
    if (/\/user\/(login|signup)$/.test(url)) {
      csrfToken = null;
    }
    return response;
  },
  async (error: AxiosError) => {
    const config = error.config as RetryConfig | undefined;
    const url = config?.url ?? "";
    const method = config?.method?.toUpperCase();
    const isAuthEndpoint = /\/user\/(login|signup|refresh|csrf)$/.test(url);

    if (
      error.response?.status === 403 &&
      config &&
      !config.csrfRetry &&
      method &&
      !["GET", "HEAD", "OPTIONS", "TRACE"].includes(method) &&
      !/\/user\/csrf$/.test(url)
    ) {
      config.csrfRetry = true;
      csrfToken = null;
      try {
        await getCsrfToken();
        return api.request(config);
      } catch (csrfError) {
        return Promise.reject(csrfError);
      }
    }

    if (error.response?.status !== 401 || !config || config.authRetry || isAuthEndpoint) {
      return Promise.reject(error);
    }

    config.authRetry = true;
    try {
      if (!refreshRequest) {
        refreshRequest = api.post("/user/refresh").then(() => undefined).finally(() => {
          refreshRequest = null;
        });
      }
      await refreshRequest;
      return api.request(config);
    } catch (refreshError) {
      return Promise.reject(refreshError);
    }
  },
);
