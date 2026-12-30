import { createSlice, PayloadAction } from '@reduxjs/toolkit';
import { AuthRole, UserInfo } from '../../../core/types/index';

export const SESSION_HINT_KEY = 'holiday_has_session';

const setSessionHint = (active: boolean) => {
    try {
        if (active) {
            localStorage.setItem(SESSION_HINT_KEY, '1');
        } else {
            localStorage.removeItem(SESSION_HINT_KEY);
        }
    } catch {
        // Bỏ qua nếu trình duyệt chặn storage
    }
};

interface AuthState {
    userRole: AuthRole | null;
    user: UserInfo | null;
    accessToken: string | null;
    isAuthenticated: boolean;
}

const initialState: AuthState = {
    userRole: null,
    user: null,
    accessToken: null,
    isAuthenticated: false,
};

const authSlice = createSlice({
    name: 'auth',
    initialState,
    reducers: {
        setCredentials: (state, action: PayloadAction<{ user: UserInfo; accessToken: string; role: AuthRole }>) => {
            state.userRole = action.payload.role;
            state.user = action.payload.user;
            state.accessToken = action.payload.accessToken;
            state.isAuthenticated = true;
            setSessionHint(true);
        },
        logout: (state) => {
            state.userRole = null;
            state.user = null;
            state.accessToken = null;
            state.isAuthenticated = false;
            setSessionHint(false);
        },
        updateUser: (state, action: PayloadAction<UserInfo>) => {
            if (state.user) {
                state.user = { ...state.user, ...action.payload };
            }
        },
    },
});

export const { setCredentials, logout, updateUser } = authSlice.actions;
export default authSlice.reducer;
