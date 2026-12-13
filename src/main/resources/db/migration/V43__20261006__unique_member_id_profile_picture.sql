-- Enforce one profile picture per member at the schema level.
--
-- Concurrent uploads previously raced between findByMemberId and create, leaving a member
-- with two member_profile_picture rows. Every later read then threw
-- IncorrectResultSizeDataAccessException, which was swallowed to Optional.empty(), so the
-- member's picture silently and permanently vanished from all responses. Combined with the
-- member row lock taken in ResourceService before replacing a picture, this guarantees at
-- most one row per member.
--
-- Before adding the constraint, keep only the newest picture of each member. The older
-- duplicates are removed by deleting their resource rows: member_profile_picture.resource_id
-- is ON DELETE CASCADE, so their links go with them. Their files in storage cannot be removed
-- from SQL and stay there.
DELETE FROM public.resource r
 USING (SELECT p.member_id,
               p.resource_id,
               ROW_NUMBER() OVER (
                   PARTITION BY p.member_id
                   ORDER BY res.created_at DESC NULLS LAST, res.id DESC) AS rn
          FROM public.member_profile_picture p
          JOIN public.resource res ON res.id = p.resource_id) duplicate
 WHERE r.id = duplicate.resource_id
   AND duplicate.rn > 1
   AND NOT EXISTS (SELECT 1
                     FROM public.member_profile_picture other
                    WHERE other.resource_id = r.id
                      AND other.member_id <> duplicate.member_id);

-- A resource shared with another member is kept above; drop only its duplicate link here.
DELETE FROM public.member_profile_picture p
 USING (SELECT member_id,
               resource_id,
               ROW_NUMBER() OVER (
                   PARTITION BY member_id
                   ORDER BY res.created_at DESC NULLS LAST, res.id DESC) AS rn
          FROM public.member_profile_picture
          JOIN public.resource res ON res.id = resource_id) duplicate
 WHERE p.member_id = duplicate.member_id
   AND p.resource_id = duplicate.resource_id
   AND duplicate.rn > 1;

ALTER TABLE public.member_profile_picture
    ADD CONSTRAINT member_profile_picture_member_id_unique UNIQUE (member_id);
