import axios, { AxiosError, InternalAxiosRequestConfig } from "axios";
import { clearUserData, getCsrfToken, getToken, saveCsrfToken, saveToken } from "../utils/storage";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL || "http://localhost:8081";

const api = axios.create ({
  baseURL: apiBaseUrl,
  withCredentials: true, // 쿠키를 포함하여 요청 전송
});

type RetryableConfig = InternalAxiosRequestConfig & { _retry?: boolean };
type RefreshPayload = { status: string; data?: { token?: string; csrfToken?: string } };
let refreshPromise: Promise<string> | null = null;

// 요청 인터셉터: Authorization 헤더 자동 추가
api.interceptors.request.use(
  (config) => {
    const token = getToken();
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

const refreshAccessToken = async (): Promise<string> => {
  const csrfToken = getCsrfToken();
  if (!csrfToken) throw new Error("Missing CSRF token");
  const response = await axios.post<RefreshPayload>(
    `${apiBaseUrl}/users/token/refresh`,
    {},
    { withCredentials: true, headers: { "X-CSRF-Token": csrfToken } }
  );
  const accessToken = response.data.data?.token;
  const nextCsrfToken = response.data.data?.csrfToken;
  if (!accessToken || !nextCsrfToken) throw new Error("Invalid refresh response");
  const keepLogin = Boolean(localStorage.getItem("user"));
  saveToken(accessToken, keepLogin);
  saveCsrfToken(nextCsrfToken, keepLogin);
  return accessToken;
};

// 동시에 여러 요청이 만료를 만나도 갱신은 한 번만 한다.
export const refreshAccessTokenOnce = (): Promise<string> => {
  refreshPromise ??= refreshAccessToken().finally(() => { refreshPromise = null; });
  return refreshPromise;
};

api.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const config = error.config as RetryableConfig | undefined;
    const status = error.response?.status;
    const isAuthEndpoint = config?.url?.includes("/users/login")
      || config?.url?.includes("/users/demo/login")
      || config?.url?.includes("/users/oauth/")
      || config?.url?.includes("/users/token/refresh");
    if (!config || config._retry || isAuthEndpoint || status !== 401 || !getToken()) {
      return Promise.reject(error);
    }
    config._retry = true;
    try {
      const accessToken = await refreshAccessTokenOnce();
      config.headers.Authorization = `Bearer ${accessToken}`;
      return api(config);
    } catch (refreshError) {
      clearUserData();
      return Promise.reject(refreshError);
    }
  }
);

export default api;
