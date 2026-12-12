-- Photo de profil Google non gardée (Philippe, 12 décembre 2026 : « A ») : à chaque création ou mise à jour d'un compte,
-- le lien vers la photo transmis par Google (avatar_url, picture) est retiré des métadonnées. L'appli ne s'en sert pas.
-- Relançable sans risque. Ne bloque jamais la connexion : en cas d'erreur, les données restent telles quelles.
create schema if not exists prive;

create or replace function prive.sans_photo_utilisateur() returns trigger language plpgsql security definer set search_path = '' as $fn$
begin
  begin
    if new.raw_user_meta_data ? 'avatar_url' or new.raw_user_meta_data ? 'picture' then
      new.raw_user_meta_data := new.raw_user_meta_data - 'avatar_url' - 'picture';
    end if;
  exception when others then null;
  end;
  return new;
end $fn$;

create or replace function prive.sans_photo_identite() returns trigger language plpgsql security definer set search_path = '' as $fn$
begin
  begin
    if new.identity_data ? 'avatar_url' or new.identity_data ? 'picture' then
      new.identity_data := new.identity_data - 'avatar_url' - 'picture';
    end if;
  exception when others then null;
  end;
  return new;
end $fn$;

drop trigger if exists sans_photo on auth.users;
create trigger sans_photo before insert or update of raw_user_meta_data on auth.users
  for each row execute function prive.sans_photo_utilisateur();

drop trigger if exists sans_photo on auth.identities;
create trigger sans_photo before insert or update of identity_data on auth.identities
  for each row execute function prive.sans_photo_identite();

-- rattrapage des comptes existants
update auth.users set raw_user_meta_data = raw_user_meta_data - 'avatar_url' - 'picture'
  where raw_user_meta_data ? 'avatar_url' or raw_user_meta_data ? 'picture';
update auth.identities set identity_data = identity_data - 'avatar_url' - 'picture'
  where identity_data ? 'avatar_url' or identity_data ? 'picture';
