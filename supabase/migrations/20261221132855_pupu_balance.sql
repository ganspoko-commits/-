-- Immutable to clients. A rollback is a new revision of a known good snapshot.
create schema if not exists pupu_private;
revoke all on schema pupu_private from public, anon, authenticated;
create function pupu_private.valid_balance(params jsonb, actors jsonb)
returns boolean language plpgsql immutable set search_path = '' as $$
declare
    spec constant jsonb := '{"strength":[10,1,100],"agility":[10,1,100],"mass_kg":[80,10,500],"strength_ref":[10,1,100],"agility_ref":[10,1,100],"mass_ref":[80,10,500],"walk":[1.4,0.1,6],"run":[3.5,0.2,12],"sprint":[6.5,0.3,20],"crouch":[1,0.1,4],"acceleration":[4,0.2,30],"braking":[5,0.2,40],"height":[0.35,0.03,3],"gravity":[9.8,1,30],"turn_deg":[360,20,1200],"transition":[0.25,0.04,1.5],"traction":[1.2,0.1,4],"inertia":[1,0.2,5],"air_steer":[0.18,0,0.5],"recovery":[0.18,0.01,0.8],"impact_ref":[274.4,1,10000],"impact_power":[0.5,0.1,2],"phase_weight":[0.15,0,1],"momentum_weight":[0.12,0,1],"lean":[0.012,0,0.04],"lean_cap":[0.11,0,0.22],"ik_rate":[1.08,0.1,4],"ik_vertical":[5.7,0.1,10],"anchor_cap":[0.065,0.01,0.12],"foot_cap":[0.055,0.01,0.12],"contact":[0.035,0.015,0.08],"release":[0.044,0.02,0.1],"stride_rate":[1,0.8,1.2],"buffer":[0.15,0,0.4],"coyote":[0.1,0,0.25],"air_turn":[0.4,0,1],"gait_up":[0.64,0.52,0.85],"gait_down":[0.48,0.2,0.6],"stick_run":[0.65,0.3,0.85],"start_fraction":[0.4,0.1,1],"launch_fraction":[0.32,0.1,0.6],"landing_fraction":[1,0.3,2],"turn_enter":[0.75,0.2,2],"turn_exit":[0.23,0.03,0.7],"idle_speed":[0.05,0.001,0.1],"blend_jump":[0.28,0.1,0.8],"recovery_drive":[0.55,0.1,1],"step_height":[0.33,0.1,0.45],"snap":[0.35,0.1,0.55],"slope_deg":[48,15,60],"accel_s":[1,-2,2],"accel_a":[0,-2,2],"accel_m":[-1,-2,2],"brake_s":[0.5,-2,2],"brake_a":[0.5,-2,2],"brake_m":[-1,-2,2],"speed_s":[0.3,-2,2],"speed_a":[0.2,-2,2],"speed_m":[-0.3,-2,2],"jump_s":[1,-2,2],"jump_a":[0,-2,2],"jump_m":[-1,-2,2],"turn_s":[0,-2,2],"turn_a":[1,-2,2],"turn_m":[-0.5,-2,2],"blend_s":[0,-2,2],"blend_a":[-1,-2,2],"blend_m":[0.5,-2,2],"strength_min":[1,1,100],"strength_max":[100,1,100],"agility_min":[1,1,100],"agility_max":[100,1,100],"mass_kg_min":[10,10,500],"mass_kg_max":[500,10,500],"speed_min":[0.15,0.15,15],"speed_max":[15,0.15,15],"accel_min":[0.5,0.5,24],"accel_max":[24,0.5,24],"brake_min":[0.5,0.5,30],"brake_max":[30,0.5,30],"jump_min":[0.05,0.05,2],"jump_max":[2,0.05,2],"turn_min":[45,45,1080],"turn_max":[1080,45,1080],"blend_min":[0.06,0.06,0.65],"blend_max":[0.65,0.06,0.65],"recovery_min":[0.04,0.04,0.8],"recovery_max":[0.8,0.04,0.8]}'::jsonb;
    defaults jsonb;
    cfg jsonb;
    k text;
    v jsonb;
    actor jsonb;
    attr text;
begin
    if jsonb_typeof(params) <> 'object' or jsonb_typeof(actors) <> 'object' then return false; end if;
    select jsonb_object_agg(key, value->0) into defaults from jsonb_each(spec);
    cfg := defaults || params;
    for k,v in select * from jsonb_each(params) loop
        if not (spec ? k) or jsonb_typeof(v) <> 'number' or v < spec->k->1 or v > spec->k->2 then return false; end if;
    end loop;
    for k in select jsonb_object_keys(spec) loop
        if right(k,4) = '_min' and cfg->k >= cfg->(left(k,-4)||'_max') then return false; end if;
    end loop;
    if cfg->'walk' >= cfg->'run' or cfg->'run' >= cfg->'sprint' or cfg->'contact' >= cfg->'release'
        or cfg->'turn_exit' >= cfg->'turn_enter' or cfg->'gait_down' >= cfg->'gait_up'
        or cfg->'crouch' > cfg->'walk' then return false; end if;
    for k,actor in select * from jsonb_each(actors) union all select 'defaults', '{}'::jsonb loop
        if k !~ '^[a-zA-Z0-9_-]{1,48}$' or jsonb_typeof(actor) <> 'object' then return false; end if;
        if actor - array['strength','agility','mass_kg'] <> '{}'::jsonb then return false; end if;
        foreach attr in array array['strength','agility','mass_kg'] loop
            v := coalesce(actor->attr,cfg->attr);
            if jsonb_typeof(v) <> 'number' or v < cfg->(attr||'_min') or v > cfg->(attr||'_max') then return false; end if;
        end loop;
    end loop;
    return true;
end $$;
revoke all on function pupu_private.valid_balance(jsonb,jsonb) from public,anon,authenticated;
create table public.pupu_balance (
    channel text not null check (channel in ('beta','stable')),
    version integer not null check(version > 0),
    parameters jsonb not null default '{}',
    characters jsonb not null default '{}',
    created_at timestamptz not null default now(),
    primary key(channel,version),
    check(octet_length(parameters::text) + octet_length(characters::text) < 32768),
    check(pupu_private.valid_balance(parameters,characters))
);
alter table public.pupu_balance enable row level security;
revoke all on public.pupu_balance from public,anon,authenticated;
grant select on public.pupu_balance to authenticated;
create policy read_pupu_balance on public.pupu_balance for select to authenticated using (true);
insert into public.pupu_balance(channel,version,characters) values
('beta',1,'{"player":{"strength":10,"agility":10,"mass_kg":80}}'),('stable',1,'{}');
