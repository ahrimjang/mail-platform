import { useEffect } from "react";
import { Navigate, Route, Routes, useLocation } from "react-router-dom";
import { AuthProvider, useAuth } from "./outpace/auth";
import { useSeo } from "./seo";
import Tools from "./pages/Tools";
import ListCleaner from "./pages/ListCleaner";
import AppShell from "./components/AppShell";
import Login from "./pages/Login";
import Signup from "./pages/Signup";
import Dashboard from "./pages/Dashboard";
import Campaigns from "./pages/Campaigns";
import NewCampaign from "./pages/NewCampaign";
import CampaignDetail from "./pages/CampaignDetail";
import Templates from "./pages/Templates";
import Emails from "./pages/Emails";
import Notifications from "./pages/Notifications";
import Approvals from "./pages/Approvals";
import Recipients from "./pages/Recipients";
import Analytics from "./pages/Analytics";
import WorkspaceSettings from "./pages/WorkspaceSettings";
import Lists from "./pages/Lists";
import EmailEditor from "./pages/EmailEditor";
import TextEditor from "./pages/TextEditor";
import HtmlEditor from "./pages/HtmlEditor";
import GuideArticle from "./pages/GuideArticle";
import { captureSignupRef } from "./outpace/signupRef";
import Makers from "./pages/Makers";
import PricingCalculator from "./pages/PricingCalculator";
import Pricing from "./pages/Pricing";
import ForgotPassword from "./pages/ForgotPassword";
import AcceptInvite from "./pages/AcceptInvite";
import ResetPassword from "./pages/ResetPassword";
import Landing from "./pages/Landing";
import Privacy from "./pages/Privacy";
import Terms from "./pages/Terms";
import VerifyEmail from "./pages/VerifyEmail";
import Developers from "./pages/Developers";
import Guide from "./pages/Guide";
import Ops from "./pages/Ops";
import OpsWorkspace from "./pages/OpsWorkspace";

/* Gate: send unauthenticated users to /login; render children otherwise. */
function RequireAuth({ children }: { children: React.ReactNode }) {
  const { token } = useAuth();
  return token ? <>{children}</> : <Navigate to="/login" replace />;
}

/* Auth screens bounce to the dashboard once a session exists. */
function AuthOnly({ children }: { children: React.ReactNode }) {
  const { token } = useAuth();
  return token ? <Navigate to="/" replace /> : <>{children}</>;
}

/* 루트 게이트: 로그인 상태면 콘솔 셸, 아니면 "/"에서만 소개 랜딩을 보여주고
   그 외 콘솔 경로는 로그인으로 보낸다. */
function ShellGate() {
  const { token } = useAuth();
  const { pathname } = useLocation();
  if (token) return <AppShell />;
  return pathname === "/" ? <Landing /> : <Navigate to="/login" replace />;
}
function AppRoutes() {
  // 경로별 title·description·canonical·OG 갱신 (공개 페이지만 색인, 나머지는 noindex)
  useSeo();
  // 가입 유입 경로(?ref=) — 어느 페이지로 들어왔든 가입 때까지 들고 있는다
  const { search } = useLocation();
  useEffect(() => { captureSignupRef(search); }, [search]);
  return (
    <Routes>
      <Route path="/login" element={<AuthOnly><Login /></AuthOnly>} />
      <Route path="/signup" element={<AuthOnly><Signup /></AuthOnly>} />
      {/* 요금제: 가입 전 방문자도 보는 공개 페이지 — 게이트 없음 */}
      <Route path="/pricing" element={<Pricing />} />
      <Route path="/makers" element={<Makers />} />
      <Route path="/pricing/calculator" element={<PricingCalculator />} />
      {/* 무료 도구 — 가입 없이 쓰는 공개 페이지 */}
      <Route path="/tools" element={<Tools />} />
      <Route path="/tools/list-cleaner" element={<ListCleaner />} />
      {/* 비밀번호 재설정: 메일 링크로 진입하므로 게이트 없음 */}
      <Route path="/forgot-password" element={<AuthOnly><ForgotPassword /></AuthOnly>} />
      <Route path="/reset-password" element={<ResetPassword />} />
      {/* 초대 메일의 링크가 도착하는 곳 — 토큰이 자격이라 로그인 없이 열린다 */}
      <Route path="/accept-invite" element={<AcceptInvite />} />
      {/* 약관류 공개 문서 — 게이트 없음 */}
      <Route path="/privacy" element={<Privacy />} />
      <Route path="/terms" element={<Terms />} />
      {/* 가입 이메일 인증: 메일 링크로 진입하므로 게이트 없음 */}
      <Route path="/verify-email" element={<VerifyEmail />} />
      {/* 구독 API 연동 가이드 — 공개 문서 */}
      <Route path="/developers" element={<Developers />} />
      {/* 사용 가이드 — 가입 전 방문자도 보는 공개 문서 */}
      <Route path="/guide" element={<Guide />} />
      <Route path="/guide/:slug" element={<GuideArticle />} />

      {/* App shell (top nav) wraps the primary screens. 비로그인 "/"는 소개 랜딩. */}
      <Route path="/" element={<ShellGate />}>
        <Route index element={<Dashboard />} />
        <Route path="campaigns" element={<Campaigns />} />
        <Route path="campaigns/new" element={<NewCampaign />} />
        <Route path="campaigns/:id" element={<CampaignDetail />} />
        <Route path="templates" element={<Templates />} />
        <Route path="emails" element={<Emails />} />
        <Route path="recipients" element={<Recipients />} />
        <Route path="lists" element={<Lists />} />
        <Route path="analytics" element={<Analytics />} />
        <Route path="settings" element={<WorkspaceSettings />} />
        <Route path="notifications" element={<Notifications />} />
        <Route path="approvals" element={<Approvals />} />
        {/* 플랫폼 운영자 콘솔 — 메뉴는 권한 있는 계정에만 보이고, 실제 게이트는 서버 403 */}
        <Route path="ops" element={<Ops />} />
        <Route path="ops/workspaces/:id" element={<OpsWorkspace />} />
      </Route>

      {/* Full-screen editors live outside the shell. */}
      <Route path="/editor" element={<RequireAuth><EmailEditor /></RequireAuth>} />
      <Route path="/editor/:id" element={<RequireAuth><EmailEditor /></RequireAuth>} />
      <Route path="/editor/text" element={<RequireAuth><TextEditor /></RequireAuth>} />
      <Route path="/editor/text/:id" element={<RequireAuth><TextEditor /></RequireAuth>} />
      <Route path="/editor/html" element={<RequireAuth><HtmlEditor /></RequireAuth>} />
      <Route path="/editor/html/:id" element={<RequireAuth><HtmlEditor /></RequireAuth>} />

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

export default function App() {
  return (
    <AuthProvider>
      <AppRoutes />
    </AuthProvider>
  );
}
