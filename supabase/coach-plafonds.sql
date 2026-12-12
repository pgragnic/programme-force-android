-- Plafonds du coach par ancienneté de compte (audit de sécurité du 22 novembre 2026, point 5 ;
-- Philippe, 17 h 19 : « Oui pour 2 et 3 » à une variante du plafond global ; 17 h 22 : « Ok » aux chiffres 300 et 3 000).
-- Remplace coach_tick de coach-garde.sql. Avant : 1 500 messages par jour pour toute l'appli, puis coach bloqué pour tous.
-- Après :
--   - 40 messages par jour et par compte (inchangé, contrôlé par la fonction clever-service) ;
--   - comptes de moins de 7 jours : 300 messages par jour à se partager entre eux ; les comptes plus anciens n'y sont pas soumis,
--     donc une création de comptes en masse ne bloque plus les utilisateurs installés ;
--   - plafond de sécurité : 3 000 messages par jour pour toute l'appli (protège la facture).
-- Au-delà du plafond commun, coach_tick renvoie 999 et la fonction répond « quota_commun » (« Le coach est très demandé aujourd'hui »).
-- Revue du 12 décembre 2026 (point C2, accord de Philippe « GO pour le tout ! ») : une demande refusée n'est plus comptée. Avant, un compte
-- au-delà de ses 40 messages continuait de faire monter son compteur (41, 42…), qui remplissait les plafonds communs (300 et 3 000)
-- et pouvait bloquer le coach pour tous. Désormais : au-delà de 40, coach_tick renvoie 41 sans rien compter ; les totaux communs ne
-- comptent au plus que 40 messages par compte (compteurs déjà gonflés compris). Jour du compteur : date UTC, explicitement.
-- À passer avec deploy-supabase.yml (sql = coach-plafonds.sql), avec l'accord de Philippe. Relançable sans risque.

create or replace function public.coach_tick() returns int
language plpgsql security definer set search_path = public as $$
declare k int; mine int; total int; total_nouveaux int; nouveau boolean; jour date := (now() at time zone 'utc')::date;
begin
  if auth.uid() is null then raise exception 'non connecté'; end if;
  -- plafond du compte (40 par jour) : refusé sans compter
  select coalesce((select n from coach_usage where user_id = auth.uid() and day = jour), 0) into mine;
  if mine >= 40 then return 41; end if;
  -- plafond de sécurité, toute l'appli (40 au plus par compte)
  select coalesce(sum(least(n, 40)), 0) into total from coach_usage where day = jour;
  if total >= 3000 then return 999; end if;
  -- compte de moins de 7 jours : plafond commun aux nouveaux comptes
  select a.created_at > now() - interval '7 days' into nouveau from auth.users a where a.id = auth.uid();
  if coalesce(nouveau, true) then
    select coalesce(sum(least(u.n, 40)), 0) into total_nouveaux
      from coach_usage u join auth.users a on a.id = u.user_id
      where u.day = jour and a.created_at > now() - interval '7 days';
    if total_nouveaux >= 300 then return 999; end if;
  end if;
  insert into coach_usage(user_id, day, n) values (auth.uid(), jour, 1)
  on conflict (user_id, day) do update set n = coach_usage.n + 1
  returning n into k;
  return k;
end $$;
revoke all on function public.coach_tick() from public, anon;
grant execute on function public.coach_tick() to authenticated;
