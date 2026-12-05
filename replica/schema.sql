-- Schema for the MaxPlayer rebuild (working name: see replica-brand).
--
-- PART A  On-device database (SQLite through Room). Phase 1. Holds everything the app needs offline.
-- PART B  Cloud database (Postgres on Supabase). Phase 2, only when accounts and sync are built.
--
-- Times: SQLite stores unix seconds in UTC as INTEGER. Postgres uses timestamptz.
-- Provider data (channels, movies, series, episodes, guide) is never uploaded to the cloud.


-- ============================================================================
-- PART A: ON-DEVICE (SQLite / Room)
-- ============================================================================

PRAGMA foreign_keys = ON;

-- A profile is a sub-user. Phase 1 has exactly one, created at install.
CREATE TABLE profile (
  id                INTEGER PRIMARY KEY,
  cloud_id          TEXT UNIQUE,                        -- set when synced (phase 2)
  name              TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 40),
  pin_hash          TEXT,                               -- never synced, see architecture.md
  parental_enabled  INTEGER NOT NULL DEFAULT 0 CHECK (parental_enabled IN (0, 1)),
  created_at        INTEGER NOT NULL DEFAULT (strftime('%s', 'now')),
  updated_at        INTEGER NOT NULL DEFAULT (strftime('%s', 'now'))
);
INSERT INTO profile (id, name) VALUES (1, 'Default');

-- App-wide settings, one row only.
CREATE TABLE app_setting (
  id                INTEGER PRIMARY KEY CHECK (id = 1),
  language          TEXT NOT NULL DEFAULT 'system',
  player_engine     TEXT NOT NULL DEFAULT 'exo' CHECK (player_engine IN ('exo', 'vlc')),
  epg_update_hours  INTEGER NOT NULL DEFAULT 24 CHECK (epg_update_hours IN (0, 6, 12, 24, 48)),  -- 0 = manual only
  user_agent        TEXT,                               -- custom User-Agent, some providers answer 403 to unknown ones
  ads_removed       INTEGER NOT NULL DEFAULT 0 CHECK (ads_removed IN (0, 1)),
  updated_at        INTEGER NOT NULL DEFAULT (strftime('%s', 'now'))
);
INSERT INTO app_setting (id) VALUES (1);

-- A source is one M3U playlist or one Xtream Codes account the user owns.
-- Anything that can hold a password (the M3U URL, the Xtream password) is encrypted with an
-- Android Keystore key before it is written.
CREATE TABLE source (
  id               INTEGER PRIMARY KEY,
  cloud_id         TEXT UNIQUE,
  type             TEXT NOT NULL CHECK (type IN ('m3u', 'xtream')),
  name             TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  url_cipher       BLOB,                                -- m3u: the playlist URL
  file_uri         TEXT,                                -- m3u: a local file picked by the user
  server           TEXT,                                -- xtream: https://host:port
  username         TEXT,                                -- xtream
  secret_cipher    BLOB,                                -- xtream: the password
  epg_url          TEXT,
  last_sync_at     INTEGER,
  sync_status      TEXT NOT NULL DEFAULT 'never' CHECK (sync_status IN ('never', 'running', 'ok', 'failed')),
  sync_error       TEXT,
  created_at       INTEGER NOT NULL DEFAULT (strftime('%s', 'now')),
  updated_at       INTEGER NOT NULL DEFAULT (strftime('%s', 'now')),
  CHECK (
    (type = 'm3u'    AND (url_cipher IS NOT NULL OR file_uri IS NOT NULL))
    OR
    (type = 'xtream' AND server IS NOT NULL AND username IS NOT NULL AND secret_cipher IS NOT NULL)
  )
);

-- remote_id is the provider's category id (xtream) or the group-title text (m3u).
CREATE TABLE category (
  id          INTEGER PRIMARY KEY,
  source_id   INTEGER NOT NULL REFERENCES source (id) ON DELETE CASCADE,
  kind        TEXT NOT NULL CHECK (kind IN ('live', 'movie', 'series')),
  remote_id   TEXT NOT NULL,
  name        TEXT NOT NULL,
  position    INTEGER NOT NULL DEFAULT 0,
  UNIQUE (source_id, kind, remote_id)
);
CREATE INDEX ix_category_list ON category (source_id, kind, position);

-- item_key is the stable identity of an item across re-imports: the provider's stream id,
-- else the tvg-id, else a hash of group + name. Favorites point at item_key, not at id,
-- so a re-import never loses them.
CREATE TABLE channel (
  id              INTEGER PRIMARY KEY,
  source_id       INTEGER NOT NULL REFERENCES source (id) ON DELETE CASCADE,
  category_id     INTEGER REFERENCES category (id) ON DELETE SET NULL,
  item_key        TEXT NOT NULL,
  number          INTEGER,
  name            TEXT NOT NULL,
  logo_url        TEXT,
  stream_ref      TEXT NOT NULL,                        -- xtream: stream id. m3u: the stream URL
  epg_channel_id  TEXT,
  catchup_days    INTEGER NOT NULL DEFAULT 0 CHECK (catchup_days >= 0),
  position        INTEGER NOT NULL DEFAULT 0,
  UNIQUE (source_id, item_key)
);
CREATE INDEX ix_channel_category ON channel (category_id, position);
CREATE INDEX ix_channel_epg      ON channel (source_id, epg_channel_id);

CREATE TABLE movie (
  id            INTEGER PRIMARY KEY,
  source_id     INTEGER NOT NULL REFERENCES source (id) ON DELETE CASCADE,
  category_id   INTEGER REFERENCES category (id) ON DELETE SET NULL,
  item_key      TEXT NOT NULL,
  title         TEXT NOT NULL,
  poster_url    TEXT,
  plot          TEXT,
  stream_ref    TEXT NOT NULL,
  container     TEXT,                                   -- file extension the provider reports (mp4, mkv...)
  position      INTEGER NOT NULL DEFAULT 0,
  UNIQUE (source_id, item_key)
);
CREATE INDEX ix_movie_category ON movie (category_id, position);

CREATE TABLE series (
  id            INTEGER PRIMARY KEY,
  source_id     INTEGER NOT NULL REFERENCES source (id) ON DELETE CASCADE,
  category_id   INTEGER REFERENCES category (id) ON DELETE SET NULL,
  item_key      TEXT NOT NULL,
  title         TEXT NOT NULL,
  poster_url    TEXT,
  plot          TEXT,
  position      INTEGER NOT NULL DEFAULT 0,
  UNIQUE (source_id, item_key)
);
CREATE INDEX ix_series_category ON series (category_id, position);

-- Episodes are fetched when a series is opened (get_series_info), not during the main import.
CREATE TABLE episode (
  id          INTEGER PRIMARY KEY,
  series_id   INTEGER NOT NULL REFERENCES series (id) ON DELETE CASCADE,
  season      INTEGER NOT NULL CHECK (season >= 0),
  number      INTEGER NOT NULL CHECK (number >= 0),
  title       TEXT,
  stream_ref  TEXT NOT NULL,
  container   TEXT,
  UNIQUE (series_id, season, number)
);

-- Guide data. Past programs are kept for as long as catch-up needs them, then pruned.
CREATE TABLE epg_program (
  id              INTEGER PRIMARY KEY,
  source_id       INTEGER NOT NULL REFERENCES source (id) ON DELETE CASCADE,
  epg_channel_id  TEXT NOT NULL,
  start_at        INTEGER NOT NULL,                     -- unix seconds, UTC
  end_at          INTEGER NOT NULL,
  title           TEXT NOT NULL,
  description     TEXT,
  CHECK (end_at > start_at),
  UNIQUE (source_id, epg_channel_id, start_at)          -- also serves the "what is on this channel" lookup
);
CREATE INDEX ix_epg_end ON epg_program (end_at);        -- pruning and "what is on now"

CREATE TABLE favorite (
  id          INTEGER PRIMARY KEY,
  profile_id  INTEGER NOT NULL REFERENCES profile (id) ON DELETE CASCADE,
  source_id   INTEGER NOT NULL REFERENCES source (id)  ON DELETE CASCADE,
  kind        TEXT NOT NULL CHECK (kind IN ('live', 'movie', 'series')),
  item_key    TEXT NOT NULL,
  created_at  INTEGER NOT NULL DEFAULT (strftime('%s', 'now')),
  UNIQUE (profile_id, source_id, kind, item_key)
);
CREATE INDEX ix_favorite_source ON favorite (source_id);

-- A locked category asks for the PIN. Keyed by the provider's category id so it survives re-imports.
CREATE TABLE category_lock (
  profile_id          INTEGER NOT NULL REFERENCES profile (id) ON DELETE CASCADE,
  source_id           INTEGER NOT NULL REFERENCES source (id)  ON DELETE CASCADE,
  kind                TEXT NOT NULL CHECK (kind IN ('live', 'movie', 'series')),
  category_remote_id  TEXT NOT NULL,
  PRIMARY KEY (profile_id, source_id, kind, category_remote_id)
) WITHOUT ROWID;
CREATE INDEX ix_category_lock_source ON category_lock (source_id);

-- Search index. Rebuilt for one source at the end of each sync, in the same transaction.
CREATE VIRTUAL TABLE catalog_fts USING fts4 (
  name,
  kind,
  source_id,
  item_key,
  tokenize = unicode61
);


-- ============================================================================
-- PART B: CLOUD (Postgres on Supabase). Phase 2.
-- Access rules: row level security on every table, one policy per table on user_id.
-- Ownership is also enforced by composite foreign keys, so a row can never point
-- at another user's sub-user or source even if a policy is wrong.
-- ============================================================================

create function set_updated_at() returns trigger
language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end $$;

-- Caps rows per account (5 devices, 5 sub-users). The advisory lock makes two
-- simultaneous inserts for the same account line up, so the cap cannot be beaten by a race.
create function enforce_row_limit() returns trigger
language plpgsql as $$
declare
  max_rows     int;
  current_rows int;
begin
  max_rows := tg_argv[0]::int;
  perform pg_advisory_xact_lock(hashtext(tg_table_name || new.user_id::text));
  execute format('select count(*) from %I where user_id = $1', tg_table_name)
    into current_rows using new.user_id;
  if current_rows >= max_rows then
    raise exception '% limit reached (max %)', tg_table_name, max_rows
      using errcode = 'check_violation';
  end if;
  return new;
end $$;

create table sub_users (
  id                uuid primary key default gen_random_uuid(),
  user_id           uuid not null references auth.users (id) on delete cascade,
  name              text not null check (char_length(name) between 1 and 40),
  parental_enabled  boolean not null default false,
  created_at        timestamptz not null default now(),
  updated_at        timestamptz not null default now(),
  unique (id, user_id)
);
create index on sub_users (user_id);
create trigger sub_users_limit before insert on sub_users
  for each row execute function enforce_row_limit(5);
create trigger sub_users_touch before update on sub_users
  for each row execute function set_updated_at();

create table devices (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references auth.users (id) on delete cascade,
  device_key    text not null check (char_length(device_key) between 8 and 128),  -- random id the app makes on first run
  name          text not null check (char_length(name) between 1 and 80),
  platform      text not null check (platform in ('android', 'android_tv', 'fire_tv')),
  last_seen_at  timestamptz not null default now(),
  created_at    timestamptz not null default now(),
  unique (user_id, device_key)
);
create index on devices (user_id);
create trigger devices_limit before insert on devices
  for each row execute function enforce_row_limit(5);

-- payload_cipher is the connection (URL, or server + username + password) encrypted ON THE DEVICE
-- with a key the server never sees. The server only stores the opaque blob.
create table sources (
  id              uuid primary key default gen_random_uuid(),
  user_id         uuid not null references auth.users (id) on delete cascade,
  type            text not null check (type in ('m3u', 'xtream')),
  name            text not null check (char_length(name) between 1 and 80),
  payload_cipher  bytea not null,
  cipher_version  int not null default 1,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now(),
  unique (id, user_id)
);
create index on sources (user_id);
create trigger sources_touch before update on sources
  for each row execute function set_updated_at();

create table favorites (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null references auth.users (id) on delete cascade,
  sub_user_id  uuid not null,
  source_id    uuid not null,
  kind         text not null check (kind in ('live', 'movie', 'series')),
  item_key     text not null,
  created_at   timestamptz not null default now(),
  foreign key (sub_user_id, user_id) references sub_users (id, user_id) on delete cascade,
  foreign key (source_id,   user_id) references sources   (id, user_id) on delete cascade,
  unique (sub_user_id, source_id, kind, item_key)
);
create index on favorites (user_id);
create index on favorites (source_id, user_id);

create table settings (
  user_id           uuid primary key references auth.users (id) on delete cascade,
  language          text not null default 'system',
  player_engine     text not null default 'exo' check (player_engine in ('exo', 'vlc')),
  epg_update_hours  int not null default 24 check (epg_update_hours in (0, 6, 12, 24, 48)),
  updated_at        timestamptz not null default now()
);
create trigger settings_touch before update on settings
  for each row execute function set_updated_at();

-- Written only by the verify-purchase Edge Function (service role) after it checks the purchase
-- with Google. Users can read their own row and nothing else.
create table entitlements (
  user_id         uuid primary key references auth.users (id) on delete cascade,
  ads_removed     boolean not null default false,
  store           text check (store in ('google_play')),
  purchase_token  text,
  verified_at     timestamptz,
  updated_at      timestamptz not null default now()
);

-- Row level security
alter table sub_users    enable row level security;
alter table devices      enable row level security;
alter table sources      enable row level security;
alter table favorites    enable row level security;
alter table settings     enable row level security;
alter table entitlements enable row level security;

create policy own_rows on sub_users for all
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy own_rows on devices for all
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy own_rows on sources for all
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy own_rows on favorites for all
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy own_rows on settings for all
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy read_own on entitlements for select
  using (user_id = (select auth.uid()));

-- Registers or refreshes this device. It updates first and inserts only if nothing was updated:
-- INSERT ... ON CONFLICT would run the 5-device check on the proposed row BEFORE it notices the
-- device already exists, and would refuse a known device once the account is full.
create function register_device(p_device_key text, p_name text, p_platform text)
returns uuid
language plpgsql
security invoker
set search_path = public
as $$
declare
  v_id uuid;
begin
  update devices
     set last_seen_at = now(), name = p_name
   where user_id = (select auth.uid()) and device_key = p_device_key
   returning id into v_id;

  if v_id is null then
    insert into devices (user_id, device_key, name, platform)
    values ((select auth.uid()), p_device_key, p_name, p_platform)
    returning id into v_id;
  end if;

  return v_id;
end $$;
