const baseUrl = Deno.env.get("SUPABASE_URL") ?? "";
const publicKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const privateKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const roles = new Set(["coordinator", "volunteer", "caregiver", "donor"]);
const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const uuidPattern = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i;
const temporaryPattern = /^[A-Z2-7]{32}$/;

function reply(status: number, body: Record<string, unknown>): Response {
  return Response.json(body, { status, headers: { "Cache-Control": "no-store" } });
}

function failure(status: number, message: string): Response {
  return reply(status, { message });
}

function text(value: unknown): string {
  return typeof value === "string" ? value : "";
}

function temporaryPassword(): string {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  return Array.from(bytes, (byte) => alphabet[byte & 31]).join("");
}

async function hash(secret: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(secret));
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function supabase(path: string, key: string, token: string, body?: Record<string, unknown>) {
  return fetch(baseUrl + path, {
    method: body ? "POST" : "GET",
    headers: { apikey: key, Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
    redirect: "error",
    signal: AbortSignal.timeout(8000),
  });
}

function rpc(name: string, args: Record<string, unknown>) {
  return supabase("/rest/v1/rpc/" + name, privateKey, privateKey, args);
}

async function manage(request: Request, body: Record<string, unknown>) {
  const token = request.headers.get("Authorization")?.match(/^Bearer ([^\s]+)$/i)?.[1];
  if (!token) return failure(401, "Vui lòng đăng nhập bằng tài khoản điều phối viên.");
  const userResponse = await supabase("/auth/v1/user", publicKey, token);
  if (userResponse.status >= 500) return failure(503, "Chưa xác minh được tài khoản. Hãy thử lại.");
  if (!userResponse.ok) return failure(401, "Phiên đăng nhập không hợp lệ.");
  const user = await userResponse.json();
  if (typeof user.id !== "string") return failure(401, "Phiên đăng nhập không hợp lệ.");
  if (body.action === "list") {
    const search = text(body.search).trim();
    const offset = body.offset ?? 0;
    if (search.length > 254 || typeof offset !== "number" || !Number.isSafeInteger(offset) || offset < 0) {
      return failure(400, "Thông tin tìm kiếm không hợp lệ.");
    }
    return managementResult(await rpc("list_app_accounts", { p_actor: user.id, p_search: search, p_offset: offset }));
  }
  if (body.action === "cancel") {
    const issuanceId = text(body.issuanceId);
    if (!uuidPattern.test(issuanceId)) {
      return failure(400, "Lượt cấp không hợp lệ.");
    }
    return managementResult(await rpc("cancel_app_issuance", { p_actor: user.id, p_issuance: issuanceId }));
  }
  const email = normalizeEmail(body.email);
  if (!email) return failure(400, "Nhập email hợp lệ.");
  return issue(user.id, email, body);
}

function normalizeEmail(value: unknown): string | null {
  const email = text(value).trim().toLowerCase();
  return email.length <= 254 && emailPattern.test(email) ? email : null;
}

async function managementResult(result: Response) {
  if (result.status === 204) return reply(200, { cancelled: true });
  const record = await result.json();
  if (result.ok) return reply(200, record ?? { cancelled: true });
  if (record.code === "42501") return failure(403, "Chỉ điều phối viên được quản lý tài khoản.");
  if (record.code === "P0002") return failure(409, "Lượt cấp đã thay đổi hoặc đã kích hoạt. Hãy làm mới danh sách.");
  return failure(503, "Chưa thể quản lý tài khoản. Hãy thử lại.");
}

async function issue(actor: string, email: string, body: Record<string, unknown>) {
  const fullName = text(body.fullName).trim();
  const role = text(body.role);
  if (!fullName || fullName.length > 120 || !roles.has(role)) {
    return failure(400, "Nhập tên hiển thị và chọn vai trò.");
  }

  const previous = body.previousIssuanceId;
  if (previous !== undefined && (typeof previous !== "string" || !uuidPattern.test(previous))) {
    return failure(400, "Lượt cấp lại không hợp lệ.");
  }
  const temporary = temporaryPassword();
  const result = await rpc("issue_app_account", {
    p_actor: actor, p_email: email, p_full_name: fullName, p_role: role, p_secret_hash: await hash(temporary), p_previous: previous ?? null,
  });
  const record = await result.json();
  if (!result.ok) {
    if (record.code === "42501") return failure(403, "Chỉ điều phối viên được cấp tài khoản.");
    if (record.code === "23505") return failure(409, "Email này đã có tài khoản.");
    if (record.code === "P0002") return failure(409, "Lượt cấp đã tồn tại hoặc thay đổi. Hãy làm mới danh sách quản lý.");
    if (record.code === "22023") return failure(400, "Thông tin cấp tài khoản không hợp lệ.");
    return failure(503, "Chưa thể cấp tài khoản. Hãy thử lại.");
  }
  return reply(200, { temporaryPassword: temporary, expiresAt: record.expiresAt });
}

async function activate(email: string, body: Record<string, unknown>) {
  const temporary = text(body.temporaryPassword).trim().toUpperCase();
  const password = text(body.password);
  if (!temporaryPattern.test(temporary)) return failure(400, "Mật khẩu tạm không hợp lệ.");
  const bytes = new TextEncoder().encode(password).length;
  if (password.length < 8 || bytes > 72 || password.trim().toUpperCase() === temporary) {
    return failure(400, "Chọn mật khẩu mới từ 8 ký tự, tối đa 72 byte và khác mật khẩu tạm.");
  }
  const check = await rpc("check_app_activation", { p_email: email, p_secret_hash: await hash(temporary) });
  if (!check.ok) return failure(503, "Chưa thể kiểm tra mật khẩu tạm. Hãy thử lại.");
  const result = await check.json();
  if (result.status === "limited") return failure(429, "Bạn đã thử nhiều lần. Hãy thử lại sau 15 phút.");
  if (result.status !== "ready") return failure(400, "Mật khẩu tạm sai, đã dùng hoặc hết hạn.");

  const created = await supabase("/auth/v1/admin/users", privateKey, privateKey, {
    id: result.issuanceId, email, password, email_confirm: true,
  });
  if (created.ok) return reply(200, { activated: true });
  if (created.status === 409 || created.status === 422) {
    const error = await created.json().catch(() => ({}));
    if (error.error_code === "email_exists" || error.error_code === "user_already_exists" || created.status === 409) {
      return failure(409, "Email này đã có tài khoản. Hãy đăng nhập.");
    }
    if (error.error_code === "weak_password") {
      return failure(400, "Mật khẩu mới chưa đáp ứng yêu cầu. Hãy chọn mật khẩu khác.");
    }
  }
  return failure(503, "Chưa xác nhận được kích hoạt. Hãy thử đăng nhập hoặc kiểm tra lại mật khẩu tạm.");
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return failure(405, "Chỉ hỗ trợ POST.");
  if (!baseUrl || !publicKey || !privateKey) return failure(503, "Dịch vụ tài khoản chưa được cấu hình.");
  if (Number(request.headers.get("Content-Length")) > 4096) return failure(413, "Yêu cầu quá lớn.");
  try {
    let body: Record<string, unknown>;
    try {
      const raw = await request.text();
      if (raw.length > 4096) return failure(413, "Yêu cầu quá lớn.");
      body = JSON.parse(raw);
      if (!body || typeof body !== "object" || Array.isArray(body)) throw new Error();
    } catch {
      return failure(400, "Dữ liệu yêu cầu không hợp lệ.");
    }
    if (body.action === "issue" || body.action === "list" || body.action === "cancel") {
      return await manage(request, body);
    }
    if (body.action === "activate") {
      const email = normalizeEmail(body.email);
      if (!email) return failure(400, "Nhập email hợp lệ.");
      return await activate(email, body);
    }
    return failure(400, "Thao tác tài khoản không hợp lệ.");
  } catch {
    return failure(503, "Chưa nhận được phản hồi xác nhận. Hãy kiểm tra kết nối và thử lại.");
  }
});
