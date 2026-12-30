import axios, { AxiosRequestConfig, Method } from 'axios';
import { store } from '../store/store';
import { logout, setCredentials } from '../../features/auth';

export const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080/api/v1';
export const SERVER_BASE_URL = API_BASE_URL.replace(/\/api\/v1\/?$/, '');

export const getImageUrl = (url?: string): string => {
    if (!url) return '';
    if (url.startsWith('/uploads')) {
        return `${SERVER_BASE_URL}${url}`;
    }
    return url;
};

export const api = axios.create({
    baseURL: API_BASE_URL,
    timeout: 60000,
    headers: {
        'Content-Type': 'application/json',
    },
    withCredentials: true,
});

let isRefreshing = false;
let failedQueue: any[] = [];

const processQueue = (error: any, token: string | null = null) => {
    failedQueue.forEach(prom => {
        if (error) {
            prom.reject(error);
        } else {
            prom.resolve(token);
        }
    });
    failedQueue = [];
};

const PUBLIC_AUTH_PATHS = [
    '/auth/login',
    '/auth/register',
    '/auth/refresh',
    '/auth/google',
    '/auth/verify-2fa',
    '/auth/verify-email',
    '/auth/resend-verification',
    '/auth/forgot-password',
    '/auth/reset-password',
];

const isPublicAuthUrl = (url?: string) =>
    !!url && PUBLIC_AUTH_PATHS.some((path) => url.includes(path));

api.interceptors.request.use(
    (config) => {
        if (!isPublicAuthUrl(config.url)) {
            const token = store.getState().auth.accessToken;
            if (token && config.headers) {
                config.headers.Authorization = `Bearer ${token}`;
            }
        }
        return config;
    },
    (error) => Promise.reject(error)
);

api.interceptors.response.use(
    (response) => response.data,
    async (error) => {
        const originalRequest = error.config;
        const isAuthEndpoint = isPublicAuthUrl(originalRequest?.url);
        
        if (error.response?.status === 401 && !originalRequest._retry && !isAuthEndpoint) {
            if (isRefreshing) {
                return new Promise((resolve, reject) => {
                    failedQueue.push({ resolve, reject });
                })
                    .then(token => {
                        originalRequest.headers['Authorization'] = 'Bearer ' + token;
                        return api(originalRequest);
                    })
                    .catch(err => Promise.reject(err));
            }

            originalRequest._retry = true;
            isRefreshing = true;

            try {
                const response: any = await api.post('/auth/refresh');
                const authResponse = response.data;
                const newAccess = authResponse.accessToken;

                store.dispatch(setCredentials({ 
                    user: authResponse.user, 
                    accessToken: newAccess, 
                    role: authResponse.user.role?.toLowerCase() 
                }));

                processQueue(null, newAccess);

                originalRequest.headers['Authorization'] = 'Bearer ' + newAccess;
                return api(originalRequest);
            } catch (err: any) {
                processQueue(err, null);
                if (err.response?.status === 401 || err.response?.status === 403) {
                    const role = store.getState().auth.userRole;
                    store.dispatch(logout());
                    if (role === 'admin' || role === 'staff') {
                        window.location.href = '/admin-login';
                    } else {
                        window.location.href = '/login';
                    }
                }
                return Promise.reject(err);
            } finally {
                isRefreshing = false;
            }
        }
        return Promise.reject(error);
    }
);

export const callApi = async <T = any>(endpoint: string, method: Method = 'GET', data?: any, config?: AxiosRequestConfig): Promise<T> => {
    return api({
        url: endpoint,
        method,
        data,
        ...config
    });
};

export const uploadMediaFile = (file: File) => {
    const formData = new FormData();
    formData.append('file', file);
    return callApi<{ mediaUrl: string }>('/media/upload', 'POST', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
    });
};