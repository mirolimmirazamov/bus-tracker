// Admin haydovchi yaratadi/o'chiradi. Maxfiy service_role kaliti faqat shu yerda (serverda) turadi.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};
const json = (o: unknown, status = 200) =>
  new Response(JSON.stringify(o), { status, headers: { ...cors, "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const jwt = (req.headers.get("Authorization") ?? "").replace("Bearer ", "");
  const { data: u } = await sb.auth.getUser(jwt);
  if (!u?.user) return json({ error: "Kirish kerak" }, 401);
  const { data: me } = await sb.from("profiles").select("role").eq("id", u.user.id).single();
  if (me?.role !== "admin") return json({ error: "Ruxsat yo'q" }, 403);

  const b = await req.json();
  if (b.action === "create_driver") {
    const name = String(b.username ?? "").toLowerCase();
    if (!/^[a-z0-9._-]{3,30}$/.test(name) || String(b.password ?? "").length < 6) {
      return json({ error: "Login (3+ belgi, lotin) yoki parol (6+) noto'g'ri" }, 400);
    }
    const { data, error } = await sb.auth.admin.createUser({
      email: `${name}@bus-tracker.app`, password: b.password, email_confirm: true,
      user_metadata: { username: name },
    });
    if (error) return json({ error: error.message.includes("already") ? "Bu login band" : error.message }, 400);
    await sb.from("profiles").update({ role: "driver", bus_number: String(b.bus_number ?? "") }).eq("id", data.user.id);
    return json({ ok: true });
  }
  if (b.action === "delete_user") {
    if (b.id === u.user.id) return json({ error: "O'zingizni o'chira olmaysiz" }, 400);
    const { error } = await sb.auth.admin.deleteUser(b.id);
    return error ? json({ error: error.message }, 400) : json({ ok: true });
  }
  return json({ error: "Noma'lum amal" }, 400);
});
