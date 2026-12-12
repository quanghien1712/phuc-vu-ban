alter table bien_ban_chot_ca alter column quan_ly drop not null;
alter table bien_ban_chot_ca alter column thoi_diem_chot drop not null;
alter table bien_ban_chot_ca add column trang_thai varchar(20) not null default 'DA_CHOT';
alter table bien_ban_chot_ca add constraint chot_ca_quan_ly_required check (
  (trang_thai = 'DA_CHOT' and quan_ly is not null and thoi_diem_chot is not null) or
  (trang_thai = 'CHO_CHOT' and quan_ly is null and thoi_diem_chot is null)
);
