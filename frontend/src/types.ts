export type CampaignStatus = "DRAFT" | "QUEUED" | "EXPANDING" | "SENDING" | "COMPLETED" | "CANCELED";

export type MessageStatus =
  | "PENDING"
  | "SENDING"
  | "SENT"
  | "FAILED"
  | "BOUNCED"
  | "SUPPRESSED"
  | "CANCELED";

// One per-recipient delivery row (drill-down feed).
export interface MessageView {
  id: number;
  recipient: string;
  status: MessageStatus;
  errorMessage: string | null;
  updatedAt: string;
}

// One aggregated send-log row: N deliveries that hit `status` in the same time bucket.
export interface SendLogEntry {
  time: string;
  status: MessageStatus;
  count: number;
  detail: string | null; // representative failure reason for FAILED/BOUNCED buckets
}

// Per-variant delivery/engagement stats of an A/B campaign.
export interface VariantStats {
  variant: string; // "A" | "B"
  total: number;
  sent: number;
  opened: number;
  clicked: number;
}

export interface CampaignView {
  id: number;
  name?: string | null; // console display name; null = fall back to subject
  description?: string | null; // free-form note; null = none
  subject: string;
  status: CampaignStatus;
  total: number;
  pending: number;
  sent: number;
  failed: number;
  bounced: number;
  suppressed: number;
  opened: number;
  clicked: number;
  createdAt: string;
  senderName: string | null; // From display name (null = SMTP default)
  senderEmail: string | null; // From address (null = SMTP default)
  scheduledAt: string | null; // requested send time; null = immediate
  enqueuedAt?: string | null;  // when messages were released to the queue (= run start)
  completedAt?: string | null; // when the campaign finished draining; null while in flight/legacy
  endsAt?: string | null;      // campaign period end — engagement after this is not recorded
  createdBy?: string | null;   // who registered the campaign; null = legacy/system
  segMinOpenPercent?: number | null;  // engagement segment floor; null = whole list
  segMinClickPercent?: number | null; // engagement segment floor; null = whole list
  templateId: number | null; // content source (null = authored directly)
  templateName: string | null; // resolved at read time; null if deleted since
  emailId: number | null; // 캠페인-이메일 매핑 (소프트 참조 — 내용은 스냅샷)
  emailName: string | null; // 조회 시점 해석; 삭제됐으면 null
  listId: number | null; // audience source (null = raw addresses)
  listName: string | null; // resolved at read time; null if deleted since
  // A/B winner flow (all null/absent for split-only A/B and plain campaigns):
  abTestPercent?: number | null; // share of the audience in the test; the rest gets the winner
  abEvalMetric?: string | null; // "OPEN" | "CLICK"
  abWinner?: string | null; // "A" | "B"; null until decided
  abEvaluateAt?: string | null; // when the winner gets decided; null until the test batch is out
  variants?: VariantStats[] | null; // A/B per-variant stats; null/absent = plain campaign
}

// Subject + HTML body snapshot a campaign sends (variables still unrendered).
export interface CampaignContentView {
  subject: string;
  htmlBody: string;
  // A/B variant B snapshot; null on plain campaigns (null abBodyB = body shared with A).
  abSubjectB?: string | null;
  abBodyB?: string | null;
}

// Analytics: one ranked tracked link (clicks in the selected period).
export interface LinkClicksView {
  url: string;
  clicks: number;
  uniqueMessages: number;
}

// Analytics: one (weekday, hour) bucket of the open heatmap (dayOfWeek: 1=Mon..7=Sun).
export interface OpenHeatmapCell {
  dayOfWeek: number;
  hour: number;
  opens: number;
}

// Analytics: why addresses stop receiving mail.
export interface AudienceHealthView {
  suppressionReasons: { reason: string; total: number; recent: number }[];
  listOptOuts: { listId: number; listName: string; count: number }[];
}

// One day of platform-wide activity for the dashboard chart (failed folds in bounced).
export interface DashboardDay {
  date: string; // yyyy-MM-dd
  sent: number;
  failed: number;
  opened: number;
  clicked: number;
}

export interface DashboardView {
  contacts: number;
  suppressed: number;
  daily: DashboardDay[]; // oldest first, gap-free
}

export interface TemplateView {
  id: number;
  name: string;
  subject: string;
  htmlBody: string;
  createdAt: string;
  updatedAt: string;
  // Seed key of a built-in template; null = user-authored. Built-ins are
  // editable but not deletable, and can be reset to their original content.
  builtinKey: string | null;
}

// 캠페인에 실제 쓰는 이메일 콘텐츠 — 템플릿(재사용 자산)과 구분되는 계층.
// 템플릿을 불러와 만들면 내용이 복사되고(sourceTemplateId 는 계보 추적용),
// 캠페인 등록 시 내용이 캠페인으로 스냅샷된다.
export interface EmailDraftView {
  id: number;
  name: string;
  subject: string;
  htmlBody: string;
  sourceTemplateId: number | null;
  createdAt: string;
  updatedAt: string;
  // 저장 응답에서만 채워진다 — 미지원 변수·크기 초과처럼 "보내지긴 하는데 의도와 다를" 것들
  warnings: string[];
}

// 콘솔 인앱 알림 — campaignId 는 클릭 시 이동할 캠페인(소프트 참조)
export interface NotificationView {
  id: number;
  type: string; // CAMPAIGN_COMPLETED 등
  title: string;
  campaignId: number | null;
  createdAt: string;
  readAt: string | null;
}

export interface NotificationFeedView {
  unread: number;
  items: NotificationView[];
}

export interface RenderedTemplate {
  subject: string;
  htmlBody: string;
}

export interface ContactView {
  id: number;
  email: string;
  firstName: string | null;
  lastName: string | null;
  attributes: Record<string, string>;
  createdAt: string;
  consentSource: string | null; // MANUAL | CSV_IMPORT; null = no record (legacy)
  consentedAt: string | null;
}

// One pre-enriched recipients-table row (no per-contact follow-up calls).
export interface ContactRowView {
  id: number;
  email: string;
  firstName: string | null;
  lastName: string | null;
  createdAt: string;
  consentSource: string | null;
  consentedAt: string | null;
  suppressed: boolean;
  listIds: number[];
  optOutListIds: number[];
}

export interface ContactPageView {
  rows: ContactRowView[];
  total: number;
}

export interface ContactListView {
  id: number;
  name: string;
  description: string | null;
  memberCount: number;
  createdAt: string;
}

export interface ImportResult {
  imported: number;
  skipped: number;
  rejected: number; // 배달 불가로 제외한 줄 (구문 오류·테스트 도메인·오타 의심)
  samples: { email: string; reason: string; suggestion: string | null }[];
}

export interface SubscriptionView {
  suppressed: boolean;
  reason: string | null;
  since: string | null;
}

/** 억제 목록 한 페이지 (GET /api/suppressions) — 연락처 여부와 무관한 전체 차단 주소. */
export interface SuppressionPageView {
  items: { email: string; reason: string; createdAt: string }[];
  total: number;
  byReason: { reason: string; count: number }[]; // 필터 무관 전체 집계
}

export interface UpdateContactListsRequest {
  listIds: number[];
}

export interface UpdateSubscriptionRequest {
  suppressed: boolean;
}

// Rename a contact; the email is its identity and cannot change.
export interface UpdateContactRequest {
  firstName: string | null;
  lastName: string | null;
}

// One row of a contact's activity timeline, newest first.
export type ContactActivityType =
  | "SIGNUP"
  | "SENT"
  | "BOUNCED"
  | "SUPPRESSED_SKIP"
  | "OPENED"
  | "CLICKED"
  | "UNSUBSCRIBED"
  | "LIST_OPTOUT";

export interface ContactActivityView {
  type: ContactActivityType;
  occurredAt: string;
  detail: string | null; // clicked URL / bounce reason / suppression reason / list name
  campaignId: number | null;
  campaignName: string | null;
}

// One delivery to a contact: which campaign, how it ended, when.
export interface ContactMessageView {
  messageId: number;
  campaignId: number;
  campaignName: string | null;
  status: MessageStatus;
  updatedAt: string;
}

// Editable fields of a DRAFT campaign, for the compose form to resume from.
export interface CampaignDraftView {
  id: number;
  name: string | null;
  description: string | null;
  subject: string | null;
  body: string | null;
  templateId: number | null;
  recipients: string[];
  listId: number | null;
  senderName: string | null;
  senderEmail: string | null;
  replyTo: string | null; // 회신 주소 — 발신은 서비스 도메인, 답장은 이 주소로 (V33)
  scheduledAt: string | null;
  endsAt: string | null;
  abSubjectB: string | null;
  abBodyB: string | null;
  abTestPercent: number | null;
  abEvalMetric: string | null;
  abEvalWaitMinutes: number | null;
  segMinOpenPercent: number | null;
  segMinClickPercent: number | null;
}

// One contact's engagement summary; rates are derived (opened/sent, clicked/sent).
export interface ContactEngagementView {
  contactId: number;
  email: string;
  firstName: string | null;
  lastName: string | null;
  sent: number;
  opened: number;
  clicked: number;
}

// ---- 워크스페이스 (SaaS 테넌트) ----

export interface WorkspaceView {
  id: number;
  name: string;
  plan: string;                    // STARTER | STANDARD | PRO | ENTERPRISE
  monthlySendLimit: number | null; // 월 발송 한도; null = 무제한
  contactLimit: number | null;
  memberLimit: number | null;
  sendRateCap: number | null;      // 발송 속도 설정의 플랜 상한(건/초)
  sendRatePerSec: number | null;   // 현재 발송 속도 설정
  billingRegistered: boolean;      // 결제 카드(빌링키) 등록 여부
  createdAt: string;
  memberCount: number;
  monthlySent: number; // 이번 달 발송 성공 수 — 발송량 과금의 청구 수치
  nextBillingDate: string | null; // 다음 자동 결제일(YYYY-MM-DD); null = 자동 갱신 대상 아님
  pendingPlan: string | null;     // 다음 결제일에 바꾸기로 예약된 플랜; STARTER = 해지 예약
}

// 플랜 변경이 다음 결제일로 예약됐을 때의 응답(HTTP 202) — mail-common PlanChangeResult 미러
export interface PlanChangeResult {
  receipt: PaymentView | null;
  scheduledPlan: string | null;
  effectiveDate: string | null;   // YYYY-MM-DD
}

// API 키 (mail-common ApiKeyView · ApiKeyListView · IssuedApiKeyView 미러) — 키 전체는 발급 응답에서만 온다
export interface ApiKeyView {
  id: number;
  name: string;
  prefix: string;            // 키의 앞부분(화면에서 구분용)
  scopes: string[];          // subscribe · read · draft · send
  ownerEmail: string | null; // 발급한 사람(옮겨 온 키는 null)
  migrated: boolean;         // 예전 구독 API 키에서 옮겨 온 키
  createdAt: string;
  lastUsedAt: string | null;
}
export interface ApiKeyListView {
  keys: ApiKeyView[];
  limit: number;
  sendScopeEnabled: boolean; // 발송 권한을 줄 수 있는가(플랫폼 설정)
}
export interface IssuedApiKeyView {
  key: string;
  info: ApiKeyView;
}

// 승인 대기함 (mail-common ApprovalView · ApprovalListView 미러) — API·에이전트가 올린 캠페인 초안
export interface ApprovalView {
  id: number;
  campaignId: number;        // 초안(DRAFT 캠페인) id — 작성 화면이 이 값으로 연다
  title: string;
  subject: string;
  listId: number | null;
  listName: string | null;
  recipients: number;
  source: string;            // API | AGENT | RELEASE
  keyName: string | null;
  createdAt: string;
  expiresAt: string;
  expired: boolean;
}
export interface ApprovalListView {
  items: ApprovalView[];
  pendingCount: number;
  notifyEmail: boolean;
}

// 워크스페이스 탈퇴(삭제) 신청 상태 (mail-common WorkspaceClosureView 미러)
export interface WorkspaceClosureView {
  available: boolean;          // 삭제 신청 기능이 열려 있는가(운영 설정)
  requested: boolean;
  requestedAt: string | null;
  purgeAfter: string | null;   // 이 시각까지 취소 가능
  requestedBy: string | null;
  graceDays: number;
  paidPlan: boolean;           // 정기 결제 중인가(환불 안내 확인을 받는다)
}

// 로그인 상태의 비밀번호 변경 요청 (mail-common PasswordChangeRequest 미러)
export interface PasswordChangeRequest {
  currentPassword: string;
  newPassword: string;
}

// 광고성 정보 표기 설정 (mail-common AdSettingsView 미러) — 조회 응답이자 저장 요청
export interface AdSettingsView {
  adDefault: boolean;            // 새 캠페인에서 "광고성 정보"를 기본 선택
  senderName: string | null;     // 광고 메일 본문에 표시할 전송자 명칭
  senderEmail: string | null;    // 전송자 전자우편주소
  senderPhone: string | null;    // 전송자 전화번호
  senderAddress: string | null;  // 전송자 주소
  senderInfoComplete: boolean;   // 네 항목이 모두 채워졌는가(응답 전용)
}

// 정기결제 상태 (mail-common BillingStatusView 미러) — 콘솔 상단 배너의 재료
export interface BillingStatusView {
  status: "ACTIVE" | "PAST_DUE" | null; // null = 자동 갱신 대상 아님
  nextBillingDate: string | null;
  nextRetryDate: string | null;         // PAST_DUE 인데 null 이면 재시도 소진(유예 중)
  graceUntil: string | null;            // 이날까지 결제되지 않으면 무료 플랜으로 전환
}

// ---- 플랫폼 운영자 콘솔 (/ops — 테넌트를 넘나드는 조회·조치, mail-common Ops* 미러) ----

export interface OpsWorkspaceRow {
  id: number;
  name: string;
  plan: string;
  createdAt: string;
  memberCount: number;
  ownerEmail: string | null;      // 첫 ADMIN — 문의 대응 연락처
  ownerVerified: boolean;
  monthlySent: number;
  monthlySendLimit: number | null; // null = 무제한
  attempted30d: number;            // 최근 30일 SENT+BOUNCED
  bounced30d: number;
  lastActivityAt: string | null;
  suspendedAt: string | null;      // null = 정상
  suspensionReason: string | null;
  billingRegistered: boolean;
  apiKeyIssued: boolean;
  billingPastDue: string | null;  // 결제가 밀려 있으면 요약("재시도 2026-12-25" · "유예 ~2027-01-02")
}

export interface OpsCampaignRow {
  id: number;
  workspaceId: number;
  workspaceName: string | null;
  name: string | null;
  subject: string;
  status: CampaignStatus;
  total: number;
  sent: number;
  failed: number;
  bounced: number;
  createdAt: string;
  enqueuedAt: string | null;
  completedAt: string | null;
  createdBy: string | null;
}

export interface OpsWorkspaceDetail {
  summary: OpsWorkspaceRow;
  sendRatePerSec: number | null;
  sendRateCap: number | null;
  members: WorkspaceUserView[];
  recentCampaigns: OpsCampaignRow[];
}

export interface OpsSignalsView {
  workspaces: number;
  signups7d: number;
  suspended: number;
  inFlight: number;
  failed24h: number;
  bounced24h: number;
  sent24h: number;
  aborted24h: number;
  inFlightCampaigns: OpsCampaignRow[];
  suspendedWorkspaces: OpsWorkspaceRow[];
}

/** 가입→결제 퍼널 (mail-common OpsFunnelView 미러). 단계 수는 "그 주에 가입한 워크스페이스 중 지금까지 도달한 수". */
export interface OpsFunnelWeek {
  weekStart: string | null; // 그 주의 월요일(YYYY-MM-DD); 합계 행은 null
  signups: number;
  verified: number;         // 이메일 인증
  withContact: number;      // 연락처 1건 이상
  firstSend: number;        // 발송 성공 1통 이상
  graduated: number;        // 누적 200통 이상(워밍업 졸업)
  cardRegistered: number;   // 결제 카드 등록
  paid: number;             // 승인된 결제 1건 이상
  apiKeyIssued: number;     // API 키를 직접 발급함
  subscribeApiUsed: number; // 구독 API 1회 이상 호출
  paidInterest: number;     // 로그인 상태에서 유료 요금제 알림 신청
}
export interface OpsFunnelView {
  weeks: OpsFunnelWeek[];
  total: OpsFunnelWeek;
  paidWorkspaces: number;     // 지금 유료 플랜(운영자 부여 포함)
  billedWorkspaces: number;   // 그중 자동 결제 대상
  monthlyRevenueKrw: number;  // 자동 결제 대상의 월정액 합계
  byRef: OpsFunnelWeek[];     // 유입 경로별 누적 — weekStart 자리에 경로 이름(경로 없는 가입은 null)
  byPurpose: OpsFunnelWeek[]; // 주 용도별 누적 — weekStart 자리에 용도(정하지 않았으면 null)
}

/** 워크스페이스 주 용도와 시작 안내용 준비 상태 (mail-common WorkspaceProfileView 미러) */
export interface WorkspaceProfileView {
  asked: boolean;              // 용도 질문에 답했거나 건너뛰었는가
  purpose: string | null;      // GROUP | SERVICE | NEWSLETTER | null(정하지 않음)
  apiKeyIssued: boolean;
  listCount: number;
  doubleOptIn: boolean;
}

/** 기능 알림 신청 한 줄 (mail-common OpsFeatureInterestEntry 미러) — 변경 내역 페이지 등 */
export interface OpsFeatureInterestEntry {
  feature: string;       // CHANGELOG
  email: string;
  note: string | null;   // 선택 입력
  ref: string | null;
  createdAt: string;
}

/** 공개 도구 사용 횟수 한 줄 (mail-common OpsToolUsageRow 미러) */
export interface OpsToolUsageRow {
  tool: string;   // list-cleaner …
  day: string;    // YYYY-MM-DD
  uses: number;
}

/** 유료 요금제 알림 신청 한 줄 (mail-common OpsPaidInterestEntry 미러) */
export interface OpsPaidInterestEntry {
  email: string;
  plan: string;                         // STANDARD | PRO | MORE
  expectedMonthlySends: number | null;
  workspaceId: number | null;           // 로그인 상태에서 신청했을 때만
  source: string;                       // PRICING | SETTINGS | LIMIT
  ref: string | null;
  createdAt: string;
}

/** 가입 대기 신청 한 줄 (mail-common OpsWaitlistEntry 미러) */
export interface OpsWaitlistEntry {
  email: string;
  createdAt: string;
}

export interface OpsAuditEntry {
  id: number;
  actorEmail: string;
  loginMethod: string | null; // PASSWORD | GOOGLE — 기록이 없으면 null
  action: string; // SUSPEND | UNSUSPEND | CHANGE_PLAN | REVOKE_API_KEY | ABORT_CAMPAIGN
  workspaceId: number | null;
  campaignId: number | null;
  detail: string | null;
  createdAt: string;
}

/** 캠페인 등록이 막힐 조건을 작성 전에 알려주는 상태 (GET /api/campaigns/preflight). */
export interface SendingPreflightView {
  emailVerified: boolean;
  suspended: boolean;
  suspensionReason: string | null;
  senderDomain: string | null;      // null = 발신 도메인 제한 없음
  warmupActive: boolean;
  warmupBatchLimit: number | null;  // 워밍업 중 캠페인 1건당 최대 수신자
  warmupSentRemaining: number | null; // 졸업까지 남은 누적 발송량
  plan: string;
  monthlySendLimit: number | null;  // null = 무제한
  monthlySent: number;
}

export interface PlanView {
  name: string;                    // STARTER | STANDARD | PRO | ENTERPRISE
  monthlyPriceKrw: number | null;  // null = 협의
  monthlySendLimit: number | null; // null = 무제한
  contactLimit: number | null;
  memberLimit: number | null;
  sendRateCap: number | null;
}

export interface PaymentView {
  orderId: string;
  plan: string;
  amountKrw: number;
  status: string;            // APPROVED | FAILED
  failReason: string | null;
  createdAt: string;
}

export interface UsageSnapshotView {
  periodMonth: string;      // "2026-06"
  sentCount: number;
  plan: string;
  amountKrw: number | null; // 그 달 플랜 월정액; null = 협의
  capturedAt: string;
}

export interface WorkspaceUserView {
  id: number;
  email: string;
  displayName: string | null;
  role: string; // ADMIN | OPERATOR
  createdAt: string;
  deactivated: boolean; // 비활성화된 멤버 — 로그인·API 접근이 막혀 있다
}

/** 대기 중인 초대 한 줄이자 초대 수락 화면의 내용 (mail-common InviteView 미러) */
export interface InviteView {
  id: number;
  email: string;
  role: string;          // ADMIN | OPERATOR
  workspaceName: string;
  invitedBy: string | null;
  createdAt: string;
  expiresAt: string;
}
