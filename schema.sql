-- =====================================================================================
-- Bairwa Matrimony - schema v1 (onboarding foundation)
-- Run once in Supabase > SQL Editor. Safe to read top to bottom.
--
-- Design rules:
--  * Users never INSERT profiles or touch status/approval/phone/embedding columns directly.
--    They go through RPCs (start_profile, submit_profile) or column-limited UPDATEs.
--  * Embeddings live in their own table with NO client access (server/Edge Function only).
--  * Other users cannot read profiles yet. Matching/feed will come later via a
--    SECURITY DEFINER function that returns only safe columns.
--  * Phone OTP is ON HOLD: phone_e164 / phone_verified exist but are server-only.
-- =====================================================================================

create extension if not exists vector;

-- ---------- Master data ----------------------------------------------------------------
create table if not exists public.gotras (
  id         integer generated always as identity primary key,
  name_en    text not null unique,
  name_hi    text,
  aliases    text[] not null default '{}',   -- alternate spellings for GOTRA_SEARCH
  is_active  boolean not null default true
);
-- Seed with seed_gotras.sql (generated from data/bairwa_gotras.json) after running this file.

-- ---------- Profiles -------------------------------------------------------------------
create table if not exists public.profiles (
  id                      uuid primary key references auth.users(id) on delete cascade,

  -- lifecycle (server-controlled)
  status                  text not null default 'draft'
                          check (status in ('draft','pending','approved','rejected','hidden')),
  rejection_reason        text,
  submitted_at            timestamptz,
  approved_at             timestamptz,

  -- stage 0
  account_creator         text check (account_creator in ('SELF','PARENT','SIBLING','RELATIVE')),
  consent_version         text,
  consent_at              timestamptz,
  candidate_consent       boolean not null default false,   -- candidate agrees to this profile
  phone_e164              text,                              -- ON HOLD (server-only)
  phone_verified          boolean not null default false,    -- ON HOLD (server-only)
  onboarding_stage        text not null default 'STAGE_1_BASICS'
                          check (onboarding_stage in ('STAGE_1_BASICS','STAGE_2_GOTRA',
                                 'STAGE_3_CAREER_LIFESTYLE','STAGE_4_PERSONALITY_PARTNER','REVIEW')),

  -- stage 1
  full_name               text,
  gender                  text check (gender in ('male','female')),
  dob                     date check (dob > date '1900-01-01'),
  height_cm               smallint check (height_cm between 120 and 230),
  marital_status          text check (marital_status in ('never_married','divorced','widowed','awaiting_divorce')),
  has_children            text check (has_children in ('no','yes_with_me','yes_not_with_me')),
  city                    text,
  state                   text,
  hometown                text,
  willing_to_relocate     boolean,

  -- stage 2
  self_gotra_id           integer references public.gotras(id),
  mother_gotra_id         integer references public.gotras(id),
  dadi_gotra_id           integer references public.gotras(id),
  nani_gotra_id           integer references public.gotras(id),
  nani_gotra_unknown      boolean not null default false,
  manglik_status          text check (manglik_status in ('non_manglik','manglik','anshik','unknown')),
  -- the set used by the hard filter:  NOT (a.gotra_set && b.gotra_set)
  gotra_set               integer[] generated always as
                          (array_remove(array[self_gotra_id, mother_gotra_id, dadi_gotra_id, nani_gotra_id], null)) stored,
  constraint nani_consistent check (not (nani_gotra_unknown and nani_gotra_id is not null)),

  -- stage 3
  highest_education       text,
  profession              text,
  company_name            text,
  annual_income_inr       bigint check (annual_income_inr >= 0),
  lifestyle               jsonb not null default '{}',  -- diet, smoking, drinking, family_type
  family                  jsonb not null default '{}',  -- parents' work, siblings, description

  -- stage 4
  personality_traits      jsonb not null default '{}',  -- LLM-extracted tags
  bio_summary             text,

  created_at              timestamptz not null default now(),
  updated_at              timestamptz not null default now()
);
create index if not exists profiles_gotra_set_gin on public.profiles using gin (gotra_set);
create index if not exists profiles_status_idx    on public.profiles (status);

-- Same-gotra rule, enforced in the DB as well as in the app (IS DISTINCT FROM lets NULLs through while a draft is incomplete).
-- Blocked pairs: mother vs father(own), dadi vs father(own), nani vs mother. Other overlaps can be legitimate.
alter table public.profiles drop constraint if exists gotra_mother_ne_self;
alter table public.profiles add  constraint gotra_mother_ne_self  check (mother_gotra_id is distinct from self_gotra_id   or mother_gotra_id is null);
alter table public.profiles drop constraint if exists gotra_dadi_ne_self;
alter table public.profiles add  constraint gotra_dadi_ne_self    check (dadi_gotra_id   is distinct from self_gotra_id   or dadi_gotra_id   is null);
alter table public.profiles drop constraint if exists gotra_nani_ne_mother;
alter table public.profiles add  constraint gotra_nani_ne_mother  check (nani_gotra_id   is distinct from mother_gotra_id or nani_gotra_id   is null);

-- ---------- Partner preferences --------------------------------------------------------
create table if not exists public.partner_preferences (
  profile_id        uuid primary key references public.profiles(id) on delete cascade,
  min_age           smallint check (min_age >= 18),
  max_age           smallint,
  min_height_cm     smallint,
  max_height_cm     smallint,
  min_income_inr    bigint check (min_income_inr >= 0),
  preferred_cities  text[] not null default '{}',
  preferred_states  text[] not null default '{}',
  manglik_preference text check (manglik_preference in ('non_manglik_only','any','manglik_ok')),
  -- which preferences are strict filters; the rest only influence ranking
  must_have         text[] not null default '{}'
                    check (must_have <@ array['age','height','income','location','manglik']),
  expectations_text text,                                -- free text -> desired_partner_embedding
  updated_at        timestamptz not null default now(),
  constraint age_range    check (min_age is null or max_age is null or min_age <= max_age),
  constraint height_range check (min_height_cm is null or max_height_cm is null or min_height_cm <= max_height_cm)
);

-- ---------- Embeddings (server-only) ---------------------------------------------------
create table if not exists public.profile_embeddings (
  profile_id               uuid primary key references public.profiles(id) on delete cascade,
  profile_embedding        vector(1536),
  desired_partner_embedding vector(1536),
  updated_at               timestamptz not null default now()
);

-- ---------- Chat history (lets the chat UI resume) -------------------------------------
create table if not exists public.onboarding_messages (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null references public.profiles(id) on delete cascade,
  role        text not null check (role in ('user','assistant')),
  content     text not null,
  widget      jsonb,                       -- e.g. {"type":"DATE_PICKER"} or chosen chip value
  created_at  timestamptz not null default now()
);
create index if not exists onboarding_messages_profile_idx on public.onboarding_messages (profile_id, id);

-- ---------- Admins ---------------------------------------------------------------------
create table if not exists public.admins (
  user_id uuid primary key references auth.users(id) on delete cascade
);

-- ---------- updated_at trigger ---------------------------------------------------------
create or replace function public.touch_updated_at() returns trigger
language plpgsql as $$ begin new.updated_at = now(); return new; end $$;

drop trigger if exists profiles_touch on public.profiles;
create trigger profiles_touch before update on public.profiles
  for each row execute function public.touch_updated_at();
drop trigger if exists prefs_touch on public.partner_preferences;
create trigger prefs_touch before update on public.partner_preferences
  for each row execute function public.touch_updated_at();

-- =====================================================================================
-- Row Level Security + grants
-- =====================================================================================
alter table public.gotras               enable row level security;
alter table public.profiles             enable row level security;
alter table public.partner_preferences  enable row level security;
alter table public.profile_embeddings   enable row level security;  -- no policies = no client access
alter table public.onboarding_messages  enable row level security;
alter table public.admins               enable row level security;  -- no policies = no client access

revoke all on public.gotras, public.profiles, public.partner_preferences,
              public.profile_embeddings, public.onboarding_messages, public.admins
  from anon, authenticated;

-- gotras: read-only for signed-in users
grant select on public.gotras to authenticated;
drop policy if exists gotras_read on public.gotras;
create policy gotras_read on public.gotras for select to authenticated using (is_active);

-- profiles: read own row; update ONLY whitelisted columns while draft/rejected.
-- No INSERT grant: rows are created by start_profile(). status/approval/phone are not writable.
grant select on public.profiles to authenticated;
grant update (
  account_creator, onboarding_stage,
  full_name, gender, dob, height_cm, marital_status, has_children, city, state, hometown, willing_to_relocate,
  self_gotra_id, mother_gotra_id, dadi_gotra_id, nani_gotra_id, nani_gotra_unknown, manglik_status,
  highest_education, profession, company_name, annual_income_inr, lifestyle, family,
  personality_traits, bio_summary
) on public.profiles to authenticated;

drop policy if exists profiles_select_own on public.profiles;
create policy profiles_select_own on public.profiles for select to authenticated
  using (id = auth.uid());
drop policy if exists profiles_update_own on public.profiles;
create policy profiles_update_own on public.profiles for update to authenticated
  using (id = auth.uid() and status in ('draft','rejected'))
  with check (id = auth.uid() and status in ('draft','rejected'));

-- partner preferences: own row, only while the profile is editable
grant select, insert, update on public.partner_preferences to authenticated;
drop policy if exists prefs_select_own on public.partner_preferences;
create policy prefs_select_own on public.partner_preferences for select to authenticated
  using (profile_id = auth.uid());
drop policy if exists prefs_insert_own on public.partner_preferences;
create policy prefs_insert_own on public.partner_preferences for insert to authenticated
  with check (profile_id = auth.uid() and exists
    (select 1 from public.profiles p where p.id = auth.uid() and p.status in ('draft','rejected')));
drop policy if exists prefs_update_own on public.partner_preferences;
create policy prefs_update_own on public.partner_preferences for update to authenticated
  using (profile_id = auth.uid() and exists
    (select 1 from public.profiles p where p.id = auth.uid() and p.status in ('draft','rejected')))
  with check (profile_id = auth.uid());

-- chat history: read own; insert only your own 'user' messages (assistant rows come from the Edge Function)
grant select, insert on public.onboarding_messages to authenticated;
drop policy if exists msgs_select_own on public.onboarding_messages;
create policy msgs_select_own on public.onboarding_messages for select to authenticated
  using (profile_id = auth.uid());
drop policy if exists msgs_insert_own on public.onboarding_messages;
create policy msgs_insert_own on public.onboarding_messages for insert to authenticated
  with check (profile_id = auth.uid() and role = 'user');

-- =====================================================================================
-- RPCs (SECURITY DEFINER: they run with owner rights, so they can set protected columns)
-- =====================================================================================

-- Creates the draft profile after the consent screen. Idempotent.
create or replace function public.start_profile(
  p_account_creator text, p_consent_version text, p_candidate_consent boolean
) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'not authenticated'; end if;
  if p_account_creator not in ('SELF','PARENT','SIBLING','RELATIVE') then
    raise exception 'invalid account_creator';
  end if;
  if not coalesce(p_candidate_consent, false) then
    raise exception 'consent is required';
  end if;

  insert into public.profiles (id, account_creator, consent_version, consent_at, candidate_consent)
  values (auth.uid(), p_account_creator, p_consent_version, now(), true)
  on conflict (id) do update
    set account_creator = excluded.account_creator,
        consent_version = excluded.consent_version,
        consent_at = now(), candidate_consent = true
    where public.profiles.status in ('draft','rejected');
end $$;

-- Validates completeness + age gate, then moves draft/rejected -> pending.
create or replace function public.submit_profile() returns void
language plpgsql security definer set search_path = public as $$
declare
  p public.profiles%rowtype;
  pref public.partner_preferences%rowtype;
  missing text[] := '{}';
  min_age int;
begin
  if auth.uid() is null then raise exception 'not authenticated'; end if;
  select * into p from public.profiles where id = auth.uid() for update;
  if not found then raise exception 'no profile'; end if;
  if p.status not in ('draft','rejected') then raise exception 'profile is already %', p.status; end if;

  if p.consent_at is null or not p.candidate_consent then missing := array_append(missing, 'consent'); end if;
  if coalesce(trim(p.full_name),'') = ''   then missing := array_append(missing, 'full_name'); end if;
  if p.gender is null                      then missing := array_append(missing, 'gender'); end if;
  if p.dob is null                         then missing := array_append(missing, 'dob'); end if;
  if p.height_cm is null                   then missing := array_append(missing, 'height_cm'); end if;
  if p.marital_status is null              then missing := array_append(missing, 'marital_status'); end if;
  if coalesce(trim(p.city),'') = '' or coalesce(trim(p.state),'') = '' then missing := array_append(missing, 'city_state'); end if;
  if p.self_gotra_id   is null             then missing := array_append(missing, 'self_gotra'); end if;
  if p.mother_gotra_id is null             then missing := array_append(missing, 'mother_gotra'); end if;
  if p.dadi_gotra_id   is null             then missing := array_append(missing, 'dadi_gotra'); end if;
  if p.nani_gotra_id is null and not p.nani_gotra_unknown then missing := array_append(missing, 'nani_gotra'); end if;
  if coalesce(trim(p.highest_education),'') = '' then missing := array_append(missing, 'highest_education'); end if;
  if coalesce(trim(p.profession),'') = ''        then missing := array_append(missing, 'profession'); end if;
  if p.annual_income_inr is null           then missing := array_append(missing, 'annual_income'); end if;
  if coalesce(trim(p.bio_summary),'') = '' then missing := array_append(missing, 'bio_summary'); end if;

  select * into pref from public.partner_preferences where profile_id = p.id;
  if not found then missing := array_append(missing, 'partner_preferences'); end if;

  if array_length(missing, 1) is not null then
    raise exception 'profile incomplete: %', array_to_string(missing, ', ') using errcode = 'P0001';
  end if;

  -- Age gate (confirmed by product owner): minimum 21 for male, 18 for female.
  min_age := case p.gender when 'male' then 21 else 18 end;
  if date_part('year', age(current_date, p.dob)) < min_age then
    raise exception 'below minimum age (%)', min_age using errcode = 'P0001';
  end if;

  update public.profiles
     set status = 'pending', submitted_at = now(), rejection_reason = null
   where id = p.id;
end $$;

-- Admin review. Caller must be listed in public.admins.
create or replace function public.admin_review_profile(
  p_profile uuid, p_approve boolean, p_reason text default null
) returns void
language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.admins where user_id = auth.uid()) then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if not p_approve and coalesce(trim(p_reason),'') = '' then
    raise exception 'a rejection reason is required';
  end if;
  update public.profiles
     set status = case when p_approve then 'approved' else 'rejected' end,
         approved_at = case when p_approve then now() else null end,
         rejection_reason = case when p_approve then null else p_reason end
   where id = p_profile and status = 'pending';
  if not found then raise exception 'profile not found or not pending'; end if;
end $$;

-- Account + data deletion (cascades to every table above).
create or replace function public.delete_my_account() returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'not authenticated'; end if;
  delete from auth.users where id = auth.uid();
end $$;

-- Lock RPC execution down: signed-in users only (admin check is inside the function).
revoke all on function public.start_profile(text,text,boolean)            from public, anon;
revoke all on function public.submit_profile()                            from public, anon;
revoke all on function public.admin_review_profile(uuid,boolean,text)     from public, anon;
revoke all on function public.delete_my_account()                         from public, anon;
grant execute on function public.start_profile(text,text,boolean)         to authenticated;
grant execute on function public.submit_profile()                         to authenticated;
grant execute on function public.admin_review_profile(uuid,boolean,text)  to authenticated;
grant execute on function public.delete_my_account()                      to authenticated;
