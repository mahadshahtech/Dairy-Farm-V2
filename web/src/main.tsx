import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AuthProvider } from "@/auth/AuthContext";
import { AppRoutes } from "@/routes";
import { UpdatePrompt } from "@/components/pwa/UpdatePrompt";
import { InstallHelpAutoHint } from "@/components/pwa/InstallHelp";
import "./index.css";

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 15_000,
      networkMode: "offlineFirst",
      retry: (count, err) => {
        const status = (err as { status?: number })?.status;
        if (status === 401 || status === 403 || status === 503) return false;
        return count < 1;
      },
    },
    mutations: {
      networkMode: "online",
      retry: false,
    },
  },
});

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <AppRoutes />
          <UpdatePrompt />
          <InstallHelpAutoHint />
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
);
