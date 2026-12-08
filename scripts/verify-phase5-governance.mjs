import { readFileSync } from "node:fs";
import assert from "node:assert/strict";

const worker = readFileSync("worker.js", "utf8");
const migration = readFileSync("migrations/0017_phase5_channel_group_governance.sql", "utf8");
const groupPhotoMigration = readFileSync("migrations/0020_group_photo_storage.sql", "utf8");
const phase4 = readFileSync("docs/PHASE4_PREVIEW_CAPACITY_BILLING_AUDIT.md", "utf8");
const cryptoClient = readFileSync("app/src/main/java/com/shahzad/intelligentai/MessageCrypto.kt", "utf8");
const hubApi = readFileSync("app/src/main/java/com/shahzad/intelligentai/HubApi.kt", "utf8");
const hubUi = readFileSync("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt", "utf8");
const pendingQueue = readFileSync("app/src/main/java/com/shahzad/intelligentai/HubPendingQueue.kt", "utf8");

assert.match(worker, /channelMembersMatch && method==="GET"/);
assert.match(worker, /channel\.ownerId!==user\.sub && setting\?\.visibility==="SHOW"/);
assert.match(worker, /ownerMemberIdsRemainHidden:true/);
assert.match(worker, /channelRecipientKeysMatch && method==="GET"/);
assert.match(worker, /publicKeys:\(rows\.results\|\|\[\]\)\.map\(row=>row\.publicKey\)/);

assert.match(worker, /showAuthorIds\?\{authorId:x\.authorId\}:\{\}/);
assert.match(worker, /Only this channel's Owner can change member visibility/);

assert.match(worker, /INSERT INTO group_admins\(chat_id,user_id,appointed_by\)/);
assert.match(worker, /await db\.batch\(createStatements\)/);
assert.match(worker, /Only a Group Admin can add group members/);
assert.match(worker, /Only a Group Admin can remove group members/);
assert.match(worker, /Only a Group Admin can manage Group Admins/);
assert.match(worker, /Only a Group Admin can edit group details/);
assert.match(worker, /description=String\(b\.description\|\|""\)/);
assert.match(worker, /description=\? WHERE chat_id=\? AND chat_type='GROUP'/);
assert.match(hubApi, /updateGroupDetails/);
assert.match(hubUi, /Group details/);

assert.match(worker, /Only a Group Admin can manage the invite link/);
assert.match(worker, /Only the channel Owner can appoint or replace Leaders/);
assert.match(worker, /channelLeadershipMatch && method==="GET"/);
assert.match(worker, /channelLeadersMatch && method==="PATCH"/);
assert.match(worker, /channelMiniLeadersMatch && method==="PATCH"/);
assert.match(worker, /channelTransferMatch && method==="POST"/);
assert.match(worker, /CASE WHEN c\.owner_id=\? THEN 'Owner'/);
assert.match(worker, /AS displayRole/);
assert.match(worker, /myRole:x\.myRole\|\|"Member"/);
assert.match(worker, /action==="admins" && method==="GET"/);
assert.match(worker, /groupMessageMatch && method==="DELETE"/);

assert.match(worker, /!\[2,4\]\.includes\(ids\.length\)/);
assert.match(worker, /Only a Leader can manage their own Mini Leaders/);
assert.match(worker, /A Leader may have at most two distinct Mini Leaders/);
assert.match(worker, /Only the current Owner can transfer channel ownership/);
assert.match(worker, /former Owner demoted to ordinary member/);

assert.match(worker, /group-invites\/accept/);
assert.match(worker, /INSERT OR IGNORE INTO chat_members\(chat_id,user_id\) SELECT chat_id,\? FROM group_invite_links/);
assert.match(worker, /crypto\.subtle\.digest\("SHA-256",utf8\(token\)\)/);
assert.match(worker, /datetime\('now','\+90 days'\)/);
assert.match(worker, /channelLeaveMatch && method==="POST"/);
assert.match(worker, /groupLeaveMatch && method==="POST"/);
assert.match(worker, /DELETE FROM membership_leave_audit WHERE expires_at<=CURRENT_TIMESTAMP/);
assert.match(worker, /Appoint another Group Admin before leaving this group/);
assert.match(worker, /Transfer channel ownership before leaving your own channel/);

assert.match(migration, /leadership_role IN \('LEADER','MINI_LEADER'\)/);
assert.match(migration, /A Leader may have at most two Mini Leaders/);
assert.match(migration, /member_ids_visibility TEXT NOT NULL DEFAULT 'HIDDEN'/);
assert.match(migration, /CREATE TABLE IF NOT EXISTS group_admins/);
assert.match(migration, /CREATE TABLE IF NOT EXISTS group_invite_links/);
assert.match(migration, /CREATE TABLE IF NOT EXISTS membership_leave_audit/);
assert.match(migration, /CREATE TABLE IF NOT EXISTS security_audit_access/);
assert.match(cryptoClient, /encryptTextForPublicKeys/);
assert.match(cryptoClient, /fingerprint\(ownPublicKey\)/);
assert.match(hubApi, /channelRecipientPublicKeys/);
assert.match(hubUi, /MessageCrypto\.encryptTextForPublicKeys/);
assert.match(hubUi, /isHubTransientFailure/);
assert.match(hubUi, /deliveryStatus = if \(pending\) "Pending" else "Failed"/);


assert.match(phase4, /CLOSED — AUDIT COMPLETE; UNSTARTED LOAD TESTS WAIVED/);
assert.match(phase4, /No 10-minute steady load or staged 10→5,000 VU ramp will be started/);

console.log("Phase 5 governance source checks passed. These are static contract checks; runtime authorization and Preview integration tests remain separate gates.");

// Regression checks for verified Preview governance and retry defects.

assert.match(worker, /A Leader cannot take over another Leader's Mini Leaders/);
assert.doesNotMatch(worker, /SELECT c\.channel_id AS channelId,c\.owner_id AS ownerId/);
assert.match(worker, /INSERT INTO channels\(channel_id,owner_id,name,description,icon\)/);
assert.match(worker, /Channel ownership changed before this transfer completed/);
assert.match(worker, /const transferResults=await db\.batch\(\[/);
assert.match(worker, /const publicChannel=\{channelId:channel\.channelId/);
assert.match(worker, /Number\(inserted\.meta\?\.changes\|\|0\)!==1/);
assert.match(hubUi, /filter \{ it\.status == "Pending" \}/);
assert.doesNotMatch(hubUi, /filter \{ it\.status == "Pending" \|\| it\.status == "Failed" \}/);

assert.match(hubUi, /listOf\("Chat", "Groups", "Channels", "Leadership", "Pending"\)/);
assert.match(hubUi, /Pending delivery/);
assert.match(hubUi, /loadHubPending\(vault, userId, chat.id\)/);
console.log("Community navigation and persisted pending-delivery view contracts passed.");

assert.match(worker, /action==="photo" && method==="PUT"/);
assert.match(worker, /validateAiAttachment\(mimeType,imageData,512\*1024\)/);
assert.match(worker, /Only a Group Admin can change the group photo/);
assert.match(groupPhotoMigration, /CREATE TABLE IF NOT EXISTS group_photos/);
assert.match(hubApi, /suspend fun uploadGroupPhoto/);
assert.match(hubUi, /groupPhotoPicker/);
assert.match(hubUi, /Save group details and photo/);
console.log("Group photo authorization, validation, storage, API and Android UI contracts passed.");

assert.match(pendingQueue, /data class HubPendingAction/);
assert.match(pendingQueue, /object HubPendingActionCodec/);
assert.match(hubUi, /HubPendingActionCodec\.decode/);
assert.match(hubUi, /saveHubPendingActions\(vault, userId/);
assert.match(hubUi, /vault\.putSync/);
assert.match(hubUi, /LaunchedEffect\(userId, baseUrl, token, serverConnected\)/);
assert.match(hubUi, /HubApi\.health\(baseUrl\)/);
assert.match(hubUi, /activeBottomTab == "Pending" && selectedChat == null/);
assert.match(hubUi, /executeHubPendingAction\(baseUrl, token, action\)/);
assert.match(hubUi, /GROUP_ADD_MEMBERS/);
assert.match(hubUi, /GROUP_REMOVE_MEMBER/);
assert.match(hubUi, /GROUP_APPOINT_ADMIN/);
assert.match(hubUi, /GROUP_REVOKE_INVITE/);
assert.match(hubUi, /Will retry when connection is available/);
console.log("Encrypted durable group-management queue, reconnect retry and manual retry contracts passed.");

assert.match(hubUi, /CHANNEL_VISIBILITY/);
assert.match(hubUi, /CHANNEL_LEADERS/);
assert.match(hubUi, /CHANNEL_MINI_LEADERS/);
assert.match(hubUi, /GROUP_DETAILS/);
assert.match(hubUi, /GROUP_ADD_MEMBERS/);
console.log("Offline retry queue covers idempotent Group Admin and channel governance operations.");
