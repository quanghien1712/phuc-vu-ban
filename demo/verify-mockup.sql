begin read only;

-- Run immediately after setup, before stepping through the mutable scenarios.
do $check$
begin
    if (select count(*) from nhat_ky_kiem_toan where thao_tac='MOCKUP_DATA_V1' and loai_doi_tuong='DEMO') <> 1 then
        raise exception 'Thiếu dấu nạp dữ liệu hoặc đã nạp trùng';
    end if;
    if (select count(*) from nhat_ky_kiem_toan where thao_tac='MOCKUP_CASE_V1' and loai_doi_tuong='BAN') <> 20
       or (select count(distinct trang_thai) from ban where dang_su_dung) <> 6 then
        raise exception 'Thiếu bàn mẫu hoặc trạng thái sơ đồ';
    end if;
    if (select count(distinct p.trang_thai) from phieu_dat p join nhat_ky_kiem_toan n on n.ma_doi_tuong=p.ma_phieu::text
        where n.thao_tac='MOCKUP_CASE_V1' and n.loai_doi_tuong='PHIEU_DAT') <> 4 then
        raise exception 'Thiếu một trạng thái phiếu đặt mẫu';
    end if;
    if (select count(distinct l.trang_thai) from chi_tiet_order l join orders o on o.ma_order=l.ma_order
        join nhat_ky_kiem_toan n on n.ma_doi_tuong=o.ma_ban
        where n.thao_tac='MOCKUP_CASE_V1' and n.loai_doi_tuong='BAN' and n.ly_do='CAC_TRANG_THAI_MON'
          and o.trang_thai='DANG_MO') <> 7 then
        raise exception 'Thiếu một trạng thái món trên order tổng hợp';
    end if;
    if (select count(*) from yeu_cau_duyet q join orders o on o.ma_order=q.ma_order
        where q.trang_thai='CHO_DUYET' and (
          exists (select 1 from nhat_ky_kiem_toan n where n.thao_tac='MOCKUP_CASE_V1' and n.loai_doi_tuong='BAN'
                  and n.ly_do like 'DOI_DUYET_%' and n.ma_doi_tuong=o.ma_ban and o.trang_thai='DANG_MO') or
          exists (select 1 from nhat_ky_kiem_toan n where n.thao_tac='MOCKUP_CASE_V1' and n.loai_doi_tuong='HOA_DON'
                  and n.ly_do='DOI_HUY_HOA_DON' and n.ma_doi_tuong=q.ma_hoa_don::text))) <> 7 then
        raise exception 'Thiếu yêu cầu chờ duyệt, gồm hai nhánh đóng không thu tiền';
    end if;
    if (select count(distinct h.hinh_thuc_tt) from hoa_don h join nhat_ky_kiem_toan n on n.ma_doi_tuong=h.ma_hoa_don::text
         where n.thao_tac='MOCKUP_CASE_V1' and n.loai_doi_tuong='HOA_DON' and h.trang_thai='DA_THANH_TOAN') <> 3
       or not exists (select 1 from hoa_don where trang_thai='DA_HUY' and ma_voucher='DEMO_HOAN')
       or not exists (select 1 from hoa_don where trang_thai='DA_THANH_TOAN' and ma_voucher='DEMO_DADUNG')
       or not exists (select 1 from hoa_don h join hoa_don g on h.ma_hoa_don_goc=g.ma_hoa_don
                      where g.trang_thai='DA_HUY' and h.trang_thai='DA_THANH_TOAN' and h.ma_order=g.ma_order)
       or not exists (select 1 from hoa_don where email_nhan='hoadon@example.test' and tien_mat>0 and chuyen_khoan>0
                      and tien_mat+chuyen_khoan=tong_tien) then
        raise exception 'Thiếu hình thức thu, thông tin người mua, voucher hoặc chứng từ thay thế';
    end if;
    if (select count(distinct b.trang_thai) from bien_ban_chot_ca b join nhat_ky_kiem_toan n on n.ma_doi_tuong=b.ma_bien_ban::text
        where n.thao_tac='MOCKUP_CASE_V1' and n.loai_doi_tuong='BIEN_BAN'
          and b.chenh_lech=b.tien_mat_thuc_dem-b.quy_dau_ca-b.tien_mat_he_thong) <> 2 then
        raise exception 'Thiếu biên bản chờ chốt/đã chốt hoặc sai chênh lệch quỹ';
    end if;
end
$check$;

select loai_doi_tuong as doi_tuong,count(*) as so_mau
from nhat_ky_kiem_toan where thao_tac='MOCKUP_CASE_V1' group by loai_doi_tuong order by loai_doi_tuong;
commit;
