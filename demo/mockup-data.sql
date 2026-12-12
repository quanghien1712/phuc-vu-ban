begin;

-- Only the populated demo database is eligible. The audit marker makes the setup repeatable.
do $fixture$
declare
    receptionist bigint;
    waiter bigint;
    cook bigint;
    cashier bigint;
    manager bigint;
    stamp timestamptz := clock_timestamp();
    today timestamp := date_trunc('day', stamp at time zone 'Asia/Ho_Chi_Minh');
    dinner timestamptz;
    booked timestamptz;
    row_data record;
    chosen varchar(12);
    record_id bigint;
    order_id bigint;
    original_bill bigint;
    sale_state varchar(20);
    tender varchar(20);
    subtotal numeric(12,0);
    fee numeric(12,0);
    discount numeric(12,0);
    vat_amount numeric(12,0);
    total numeric(12,0);
    cash_part numeric(12,0);
    transfer_part numeric(12,0);
    program_id bigint;
    program10 bigint;
    sample_voucher varchar(50);
    confirmed_at timestamptz;
    previous_line bigint;
    bill_row record;
    period_start timestamptz;
    period_end timestamptz;
begin
    perform pg_advisory_xact_lock(hashtext('phucvuban-mockup-scenarios-v1'));
    if exists (select 1 from nhat_ky_kiem_toan where thao_tac='MOCKUP_DATA_V1' and loai_doi_tuong='DEMO') then
        return;
    end if;

    select ma_nhan_vien into strict receptionist from nhan_vien where ten_dang_nhap='letan' and ma_vai_tro='LE_TAN';
    select ma_nhan_vien into strict waiter from nhan_vien where ten_dang_nhap='phucvu' and ma_vai_tro='PHUC_VU';
    select ma_nhan_vien into strict cook from nhan_vien where ten_dang_nhap='bep' and ma_vai_tro='BEP';
    select ma_nhan_vien into strict cashier from nhan_vien where ten_dang_nhap='thungan' and ma_vai_tro='THU_NGAN';
    select ma_nhan_vien into strict manager from nhan_vien where ten_dang_nhap='quanly' and ma_vai_tro='QUAN_LY';
    select ma_khuyen_mai into strict program_id from khuyen_mai where ma_chuong_trinh='KM15';
    select ma_khuyen_mai into strict program10 from khuyen_mai where ma_chuong_trinh='KM10';
    if (select count(*) from mon_an where ma_mon in ('MN01','MN02','MN03','MN04','MN05','MN06','MN07','MN08','MN09','MN10','MN11','MN12','MN13','MN14','MN15','MN16')) <> 16 then
        raise exception 'Thiếu các món của bộ dữ liệu demo gốc';
    end if;

    -- Additional examples belong to the mockup only. The random account passwords are discarded.
    insert into nhan_vien(ma_vai_tro,ho_ten,ten_dang_nhap,mat_khau_bam,trang_thai,khoa_den)
    values ('PHUC_VU','Nhân viên Demo · khóa quản lý','demo_khoa_quan_ly','$2a$10$7X47ClJmS3GpoLqwA2OYIeMJtprTzn5/9bpbBR0WvWGnVuGWqLN6e','DA_KHOA',null),
           ('BEP','Nhân viên Demo · khóa tạm','demo_khoa_tam','$2a$10$qrYzuwI7gtv8HrBI.hNg7.JBVRUv3Vyx3dUBNGfmUA6y8FaRckFZG','HOAT_DONG',stamp+interval '15 minutes')
    on conflict(ten_dang_nhap) do nothing;
    insert into mon_an(ma_mon,ma_danh_muc,ten_mon,don_vi_tinh,don_gia,mo_ta,dang_ban,het_mon)
    values('MN90','DM05','Trà nhài Demo','Ly',35000,'Mẫu báo hết và mở lại',true,true),
          ('MN91','DM06','Bánh gạo Demo','Đĩa',42000,'Mẫu món đã ngừng bán',false,false)
    on conflict(ma_mon) do nothing;
    insert into voucher values ('DEMO_DADUNG',program10),('DEMO_HOAN',program10) on conflict do nothing;
    insert into khuyen_mai(ma_chuong_trinh,ten_khuyen_mai,tu_ngay,den_ngay,kieu_giam,gia_tri)
    values('DEMO_HETHAN','Ưu đãi mẫu đã hết hạn','2025-01-01','2025-12-31','PHAN_TRAM',5)
    on conflict(ma_chuong_trinh) do nothing;

    dinner := (today + interval '19 hours') at time zone 'Asia/Ho_Chi_Minh';
    if dinner <= stamp + interval '45 minutes' then dinner := dinner + interval '1 day'; end if;
    booked := stamp + interval '20 minutes';
    if (booked at time zone 'Asia/Ho_Chi_Minh')::time not between time '10:00' and time '22:30' then
        booked := dinner;
    end if;

    create temporary table mockup_cases (
        case_key text primary key, preferred varchar(12), minimum integer, table_id varchar(12) unique
    ) on commit drop;
    insert into mockup_cases(case_key,preferred,minimum) values
        ('BAN_CHINH','B03',4), ('BAN_DA_GOP','B04',2), ('ORDER_RONG','B07',2),
        ('BAN_DANG_GIU','B08',2), ('BAN_DA_CHECK_IN','B10',4), ('DOI_DUYET_DONG_RONG','B11',4),
        ('DOI_DUYET_KHONG_THU','B12',4), ('THU_TIEN_MAT','B13',2), ('THU_VIETQR','B14',4),
        ('THU_KET_HOP','B15',4), ('DOI_DUYET_GIAM_GIA','B16',4), ('DOI_DUYET_BO_VE','B17',3),
        ('DOI_DUYET_HUY_MON','B18',4), ('DOI_DUYET_MIEN_PHI','B19',4), ('CAC_TRANG_THAI_MON','B20',4),
        ('GOP_THEM_HOAC_CHUYEN','B23',4), ('THU_VOUCHER','B24',4), ('ORDER_KHONG_TINH_TIEN','B25',4),
        ('KHACH_BO_VE','B26',4), ('BAN_CAN_DON','VIP01',4);

    for row_data in select * from mockup_cases order by preferred loop
        select b.ma_ban into chosen from ban b
        where b.dang_su_dung and b.trang_thai='TRONG' and b.so_cho>=row_data.minimum and b.ma_ban<>'B01'
          and not exists(select 1 from orders o where o.ma_ban=b.ma_ban and o.trang_thai='DANG_MO')
          and not exists(select 1 from phieu_dat p where p.ma_ban=b.ma_ban and p.trang_thai in ('DA_XAC_NHAN','DA_CHECK_IN')
                           and p.ngay_gio_den between stamp-interval '30 minutes' and stamp+interval '2 hours')
          and not exists(select 1 from mockup_cases m where m.table_id=b.ma_ban)
          and (b.ma_ban=row_data.preferred or not exists(select 1 from mockup_cases m where m.preferred=b.ma_ban and m.table_id is null))
        order by (b.ma_ban=row_data.preferred) desc,b.so_cho,b.ma_ban limit 1 for update of b;
        if chosen is null then raise exception 'Thiếu bàn trống cho ca mẫu %',row_data.case_key; end if;
        update mockup_cases set table_id=chosen where case_key=row_data.case_key;
        insert into nhat_ky_kiem_toan(nguoi_thuc_hien,thoi_diem,thao_tac,loai_doi_tuong,ma_doi_tuong,ly_do)
        values (manager,stamp,'MOCKUP_CASE_V1','BAN',chosen,row_data.case_key);
    end loop;

    -- MH01–MH02: all four booking states and a second day to exercise the calendar.
    for row_data in
        select * from (values
            ('BAN_DANG_GIU','An Demo · giữ bàn','0900000101',booked,2,'DA_XAC_NHAN','Ghế trẻ em'),
            ('BAN_DA_CHECK_IN','Bình Demo · đã đến','0900000102',stamp,4,'DA_CHECK_IN','Đã đối chiếu số điện thoại'),
            ('THU_TIEN_MAT','Chi Demo · báo hủy','0900000103',stamp-interval '2 hours',2,'DA_HUY','Khách đổi lịch'),
            ('THU_VIETQR','Dũng Demo · không đến','0900000104',stamp-interval '80 minutes',2,'KHONG_DEN','Quá 15 phút sau giờ hẹn'),
            ('DOI_DUYET_BO_VE','Hà Demo · đặt trước','0900000105',dinner,3,'DA_XAC_NHAN','Khách đặt trước, ưu tiên ghế cạnh cửa'),
            ('THU_KET_HOP','Linh Demo · chiều mai','0900000106',dinner+interval '1 day' - interval '30 minutes',4,'DA_XAC_NHAN','Khách gọi điện đặt')
        ) as fixtures(case_key, customer, phone, arrival, quantity, booking_state, note)
    loop
        select table_id into chosen from mockup_cases where case_key=row_data.case_key;
        if exists(select 1 from phieu_dat p where p.ma_ban=chosen and p.trang_thai in ('DA_XAC_NHAN','DA_CHECK_IN')
                  and p.ngay_gio_den > row_data.arrival-interval '2 hours' and p.ngay_gio_den < row_data.arrival+interval '2 hours') then
            raise exception 'Phiếu đang có trùng ca mẫu tại bàn %',chosen;
        end if;
        insert into phieu_dat(ma_ban,ten_khach,so_dien_thoai,ngay_gio_den,so_nguoi,khu_vuc_mong_muon,ghi_chu,trang_thai,nguoi_lap,thoi_gian_lap)
        select ma_ban,row_data.customer,row_data.phone,row_data.arrival,row_data.quantity,ma_khu_vuc,row_data.note,row_data.booking_state,receptionist,stamp-interval '3 hours'
        from ban where ma_ban=chosen returning ma_phieu into record_id;
        if row_data.case_key in ('BAN_DA_CHECK_IN','BAN_DANG_GIU') and (row_data.booking_state='DA_CHECK_IN' or booked <= stamp+interval '30 minutes') then
            update ban set trang_thai='DA_DAT',ma_phieu_giu=record_id where ma_ban=chosen;
        end if;
        insert into nhat_ky_kiem_toan(nguoi_thuc_hien,thoi_diem,thao_tac,loai_doi_tuong,ma_doi_tuong,ly_do)
        values (receptionist,stamp,'MOCKUP_CASE_V1','PHIEU_DAT',record_id::text,row_data.customer);
    end loop;

    create temporary table mockup_orders (case_key text primary key, id bigint not null) on commit drop;
    for row_data in
        select * from (values
            ('BAN_CHINH',5,'CO_KHACH'), ('ORDER_RONG',2,'CO_KHACH'), ('DOI_DUYET_DONG_RONG',3,'CO_KHACH'),
            ('DOI_DUYET_KHONG_THU',4,'CHO_THANH_TOAN'), ('THU_TIEN_MAT',2,'CHO_THANH_TOAN'),
            ('THU_VIETQR',4,'CHO_THANH_TOAN'), ('THU_KET_HOP',4,'CHO_THANH_TOAN'), ('DOI_DUYET_GIAM_GIA',4,'CHO_THANH_TOAN'),
            ('DOI_DUYET_BO_VE',3,'CHO_THANH_TOAN'), ('DOI_DUYET_HUY_MON',4,'CO_KHACH'), ('DOI_DUYET_MIEN_PHI',4,'CO_KHACH'),
            ('CAC_TRANG_THAI_MON',4,'CO_KHACH'), ('GOP_THEM_HOAC_CHUYEN',4,'CO_KHACH'),
            ('THU_VOUCHER',4,'CHO_THANH_TOAN'), ('ORDER_KHONG_TINH_TIEN',4,'CHO_THANH_TOAN'), ('KHACH_BO_VE',4,'CHO_THANH_TOAN')
        ) as fixtures(case_key, guest_count, table_state)
    loop
        select table_id into strict chosen from mockup_cases where case_key=row_data.case_key;
        insert into orders(ma_ban,so_khach,thoi_gian_mo,trang_thai,nguoi_mo)
        values(chosen,row_data.guest_count,stamp-interval '65 minutes','DANG_MO',waiter) returning ma_order into order_id;
        insert into mockup_orders values (row_data.case_key,order_id);
        update ban set trang_thai=row_data.table_state where ma_ban=chosen;
    end loop;
    select table_id into strict chosen from mockup_cases where case_key='BAN_DA_GOP';
    insert into orders(ma_ban,so_khach,thoi_gian_mo,thoi_gian_dong,trang_thai,nguoi_mo,ma_order_gop)
    values(chosen,2,stamp-interval '65 minutes',stamp-interval '50 minutes','DA_GOP',waiter,(select id from mockup_orders where case_key='BAN_CHINH'));
    update ban set trang_thai='DA_GOP',ma_ban_chinh=(select table_id from mockup_cases where case_key='BAN_CHINH') where ma_ban=chosen;
    update ban set trang_thai='DANG_DON' where ma_ban=(select table_id from mockup_cases where case_key='BAN_CAN_DON');

    -- MH11, MH20–MH22: every line state, partial cancellation and a linked replacement.
    insert into chi_tiet_order(ma_order,ma_mon,so_luong,don_gia,ghi_chu,trang_thai,nguoi_goi,thoi_gian_goi,
        nguoi_bat_dau,thoi_gian_bat_dau,nguoi_hoan_tat,thoi_gian_hoan_tat,nguoi_giao,thoi_gian_giao,ly_do_huy)
    select o.id,m.ma_mon,f.quantity,m.don_gia,f.note,f.state,waiter,stamp-interval '35 minutes',
           case when f.state in ('DANG_LAM','XONG','DA_PHUC_VU','MIEN_PHI') then cook end,
           case when f.state in ('DANG_LAM','XONG','DA_PHUC_VU','MIEN_PHI') then stamp-interval '30 minutes' end,
           case when f.state in ('XONG','DA_PHUC_VU','MIEN_PHI') then cook end,
           case when f.state in ('XONG','DA_PHUC_VU','MIEN_PHI') then stamp-interval '24 minutes' end,
           case when f.state in ('DA_PHUC_VU','MIEN_PHI') then waiter end,
           case when f.state in ('DA_PHUC_VU','MIEN_PHI') then stamp-interval '20 minutes' end,
           case when f.state in ('DA_HUY','MIEN_PHI') then f.note end
    from (values
        ('BAN_CHINH','MN09',1,'DA_PHUC_VU','Order chính đã gộp thêm khách'),
        ('GOP_THEM_HOAC_CHUYEN','MN06',1,'CHO','Có thể chuyển hoặc gộp vào bàn chính'),
        ('DOI_DUYET_HUY_MON','MN11',3,'DANG_LAM','Chờ duyệt hủy 1 trong 3 phần'),
        ('DOI_DUYET_MIEN_PHI','MN02',2,'DA_PHUC_VU','Báo lỗi một phần sau khi giao'),
        ('CAC_TRANG_THAI_MON','MN03',1,'CHO','Không tỏi'),
        ('CAC_TRANG_THAI_MON','MN05',2,'DANG_LAM','Hai phần còn lại sau khi hủy một phần'),
        ('CAC_TRANG_THAI_MON','MN14',2,'XONG','Một ly ít đá, phục vụ cần xác nhận giao'),
        ('CAC_TRANG_THAI_MON','MN01',1,'DA_PHUC_VU','Đã giao'),
        ('CAC_TRANG_THAI_MON','MN05',1,'DA_HUY','Đã duyệt hủy một phần của lượt 3 phần'),
        ('CAC_TRANG_THAI_MON','MN07',1,'HET_MON','Bếp báo hết từ lúc còn chờ'),
        ('CAC_TRANG_THAI_MON','MN06',1,'MIEN_PHI','Quản lý đã duyệt miễn phí'),
        ('CAC_TRANG_THAI_MON','MN04',1,'CHO','Món thay cho cá lăng đã hết'),
        ('DOI_DUYET_KHONG_THU','MN15',1,'DA_HUY','Khách hủy món'),
        ('ORDER_KHONG_TINH_TIEN','MN07',1,'HET_MON','Không còn món tính tiền'),
        ('ORDER_KHONG_TINH_TIEN','MN12',1,'MIEN_PHI','Món lỗi đã được miễn phí'),
        ('THU_TIEN_MAT','MN02',2,'DA_PHUC_VU','Ca tiền mặt'),
        ('THU_VIETQR','MN08',1,'DA_PHUC_VU','Ca chuyển khoản'),
        ('THU_KET_HOP','MN04',2,'DA_PHUC_VU','Ca nhận cả tiền mặt và chuyển khoản'),
        ('THU_KET_HOP','MN14',2,'DA_PHUC_VU','Có thể nhập thông tin xuất hóa đơn điện tử'),
        ('DOI_DUYET_GIAM_GIA','MN09',1,'DA_PHUC_VU','Đề nghị KM15 đang chờ'),
        ('DOI_DUYET_BO_VE','MN10',1,'DA_PHUC_VU','Khách bỏ về, đã có đề nghị'),
        ('THU_VOUCHER','MN06',2,'DA_PHUC_VU','Bàn 4 khách, thử SEN10 hoặc KM10'),
        ('KHACH_BO_VE','MN01',2,'DA_PHUC_VU','Có thể tự gửi yêu cầu khách bỏ về')
    ) f(case_key,dish,quantity,state,note) join mockup_orders o using(case_key) join mon_an m on m.ma_mon=f.dish;

    select l.ma_chi_tiet into strict previous_line from chi_tiet_order l join mockup_orders o on o.id=l.ma_order
    where o.case_key='CAC_TRANG_THAI_MON' and l.ma_mon='MN07';
    update chi_tiet_order l set ma_chi_tiet_cu=previous_line from mockup_orders o
    where o.case_key='CAC_TRANG_THAI_MON' and l.ma_order=o.id and l.ma_mon='MN04';

    insert into luot_gui_bep(ma_order,ma_gui,nguoi_gui,noi_dung_gui,ket_qua)
    select o.id,'d390a9cc-1d17-4fba-a1d8-d95c133c0001'::uuid,waiter,
        '[{"dishId":"MN03","quantity":1,"note":"Không tỏi"}]'::jsonb,
        jsonb_build_object('lines',jsonb_build_array(jsonb_build_object('id',l.ma_chi_tiet,'dishId',l.ma_mon,
            'name',m.ten_mon,'quantity',l.so_luong,'unitPrice',l.don_gia,'note',l.ghi_chu)),'warnings','[]'::jsonb)
    from mockup_orders o join chi_tiet_order l on l.ma_order=o.id join mon_an m on m.ma_mon=l.ma_mon
    where o.case_key='CAC_TRANG_THAI_MON' and l.ma_mon='MN03';

    -- MH30–MH32 and MH06: draft and historical invoices, including the three payment methods.
    create temporary table mockup_bills (case_key text primary key, id bigint not null) on commit drop;
    for row_data in
        select * from (values
            ('TIEN_MAT_DA_THU','B01','MN04',2,'TIEN_MAT','DA_THANH_TOAN',stamp-interval '40 minutes'),
            ('VIETQR_DA_THU','B05','MN08',1,'CHUYEN_KHOAN','DA_THANH_TOAN',stamp-interval '2 days'),
            ('KET_HOP_DA_THU','B06','MN09',1,'KET_HOP','DA_THANH_TOAN',stamp-interval '35 minutes'),
            ('DOI_HUY_HOA_DON','B09','MN06',1,'TIEN_MAT','DA_THANH_TOAN',stamp-interval '30 minutes'),
            ('DA_HUY_CAN_THAY_THE','B09','MN05',2,'CHUYEN_KHOAN','DA_HUY',stamp-interval '25 minutes'),
            ('DA_HUY_DA_THAY_THE','B05','MN10',1,'KET_HOP','DA_HUY',stamp-interval '1 day'),
            ('CHUNG_TU_THAY_THE','B05','MN10',1,'KET_HOP','DA_THANH_TOAN',stamp-interval '1 day'+interval '10 minutes')
        ) f(case_key,table_id,dish,quantity,method,state,paid_at)
    loop
        original_bill := null;
        if row_data.case_key = 'CHUNG_TU_THAY_THE' then
            select b.id,h.ma_order into strict original_bill,order_id from mockup_bills b join hoa_don h on h.ma_hoa_don=b.id
            where b.case_key='DA_HUY_DA_THAY_THE';
        else
            insert into orders(ma_ban,so_khach,thoi_gian_mo,thoi_gian_dong,trang_thai,nguoi_mo)
            values(row_data.table_id,4,row_data.paid_at-interval '65 minutes',row_data.paid_at,'DA_THANH_TOAN',waiter)
            returning ma_order into order_id;
            insert into chi_tiet_order(ma_order,ma_mon,so_luong,don_gia,ghi_chu,trang_thai,nguoi_goi,thoi_gian_goi,
              nguoi_bat_dau,thoi_gian_bat_dau,nguoi_hoan_tat,thoi_gian_hoan_tat,nguoi_giao,thoi_gian_giao)
            select order_id,ma_mon,row_data.quantity,don_gia,'Hóa đơn lịch sử demo','DA_PHUC_VU',waiter,row_data.paid_at-interval '52 minutes',
                   cook,row_data.paid_at-interval '48 minutes',cook,row_data.paid_at-interval '35 minutes',waiter,row_data.paid_at-interval '32 minutes'
            from mon_an where ma_mon=row_data.dish;
        end if;
        select sum(don_gia*so_luong) into strict subtotal from chi_tiet_order where ma_order=order_id and trang_thai='DA_PHUC_VU';
        sample_voucher := case row_data.case_key when 'VIETQR_DA_THU' then 'DEMO_DADUNG' when 'DA_HUY_CAN_THAY_THE' then 'DEMO_HOAN' end;
        fee := round(subtotal*0.05); discount := case when sample_voucher is not null then round(subtotal*0.1) else 0 end;
        vat_amount := round((subtotal+fee-discount)*0.08); total := subtotal+fee-discount+vat_amount;
        tender := row_data.method;
        cash_part := case tender when 'TIEN_MAT' then total when 'KET_HOP' then floor(total/2) else 0 end;
        transfer_part := total-cash_part;
        insert into hoa_don(ma_order,ma_hoa_don_goc,tien_mon,phi_phuc_vu,giam_gia,vat,tong_tien,hinh_thuc_tt,tien_mat,chuyen_khoan,
            trang_thai,thu_ngan,thoi_gian_tt,ma_so_thue,ten_doanh_nghiep,dia_chi_doanh_nghiep,email_nhan,ma_khuyen_mai,ma_voucher)
        values(order_id,original_bill,subtotal,fee,discount,vat_amount,total,tender,cash_part,transfer_part,row_data.state,cashier,row_data.paid_at,
            case when row_data.case_key='KET_HOP_DA_THU' then '0000000000' end,
            case when row_data.case_key='KET_HOP_DA_THU' then 'Công ty Demo Sen Việt' end,
            case when row_data.case_key='KET_HOP_DA_THU' then 'Địa chỉ mẫu · Hà Nội' end,
            case when row_data.case_key='KET_HOP_DA_THU' then 'hoadon@example.test' end,
            case when sample_voucher is not null then program10 end,sample_voucher)
        returning ma_hoa_don into record_id;
        insert into mockup_bills values(row_data.case_key,record_id);
        insert into chi_tiet_hoa_don select record_id,ma_chi_tiet,so_luong,don_gia*so_luong from chi_tiet_order
          where ma_order=order_id and trang_thai='DA_PHUC_VU';
    end loop;

    for row_data in select * from mockup_orders where case_key in ('THU_TIEN_MAT','THU_VIETQR','THU_KET_HOP','DOI_DUYET_GIAM_GIA','DOI_DUYET_BO_VE','THU_VOUCHER','KHACH_BO_VE') loop
        order_id := row_data.id;
        select sum(don_gia*so_luong) into subtotal from chi_tiet_order where ma_order=order_id and trang_thai='DA_PHUC_VU';
        fee := round(subtotal*0.05); vat_amount := round((subtotal+fee)*0.08); total := subtotal+fee+vat_amount;
        insert into hoa_don(ma_order,tien_mon,phi_phuc_vu,giam_gia,vat,tong_tien,trang_thai)
        values(order_id,subtotal,fee,0,vat_amount,total,'TAM_TINH') returning ma_hoa_don into record_id;
        insert into mockup_bills values(row_data.case_key,record_id);
        insert into chi_tiet_hoa_don select record_id,ma_chi_tiet,so_luong,don_gia*so_luong from chi_tiet_order
          where ma_order=order_id and trang_thai='DA_PHUC_VU';
    end loop;

    -- MH22 and MH33: all pending exception types, plus examples of a decision and withdrawal.
    insert into yeu_cau_duyet(loai,ma_order,ma_chi_tiet,ma_hoa_don,ma_khuyen_mai,tien_giam_de_xuat,so_luong,so_luong_ban_dau,
        nguoi_yeu_cau,nguoi_duyet,ly_do,ly_do_quyet_dinh,trang_thai,thoi_gian_yeu_cau,thoi_gian_duyet)
    select f.kind,o.id,l.ma_chi_tiet,b.id,case when f.kind='GIAM_GIA' then program_id end,
        case when f.kind='GIAM_GIA' then round(h.tien_mon*0.15) when f.kind='BO_VE' then h.tong_tien end,
        f.quantity,f.original,case when f.by_cashier then cashier else waiter end,
        case when f.state<>'CHO_DUYET' then case when f.state='DA_HUY' then cashier else manager end end,
        f.reason,f.decision,f.state,stamp-interval '15 minutes',case when f.state<>'CHO_DUYET' then stamp-interval '8 minutes' end
    from (values
        ('DOI_DUYET_HUY_MON','HUY_MON','MN11',null,1,3,false,'Khách đổi một trong ba phần, bếp đang làm','CHO_DUYET',null),
        ('DOI_DUYET_MIEN_PHI','MIEN_PHI','MN02',null,1,2,false,'Một phần bị lỗi sau khi giao','CHO_DUYET',null),
        ('CAC_TRANG_THAI_MON','HUY_MON','MN05',null,1,3,false,'Khách muốn hủy một phần','DA_DUYET','Đã đối chiếu với bếp và hủy đúng một phần'),
        ('CAC_TRANG_THAI_MON','MIEN_PHI','MN06',null,1,1,false,'Món lỗi đã báo quản lý','DA_DUYET','Đã xác nhận lỗi món'),
        ('CAC_TRANG_THAI_MON','HUY_MON','MN01',null,1,1,false,'Yêu cầu hủy mẫu trước khi món được giao','TU_CHOI','Món đã chế biến và khách đồng ý nhận'),
        ('DOI_DUYET_DONG_RONG','DONG_KHONG_THU_TIEN',null,null,null,0,false,'Khách rời bàn trước khi gọi món','CHO_DUYET',null),
        ('DOI_DUYET_KHONG_THU','DONG_KHONG_THU_TIEN',null,null,null,1,true,'Mọi dòng món đã hủy','CHO_DUYET',null),
        ('DOI_DUYET_GIAM_GIA','GIAM_GIA',null,'DOI_DUYET_GIAM_GIA',null,null,true,'Ưu đãi KM15 vượt ngưỡng 10%','CHO_DUYET',null),
        ('THU_TIEN_MAT','GIAM_GIA',null,'THU_TIEN_MAT',null,null,true,'Đề nghị giảm giá mẫu','TU_CHOI','Khách chưa đủ điều kiện'),
        ('THU_VIETQR','GIAM_GIA',null,'THU_VIETQR',null,null,true,'Đã gửi KM15 trước khi chọn VietQR','DA_HUY','Thu ngân rút đề nghị'),
        ('DOI_DUYET_BO_VE','BO_VE',null,'DOI_DUYET_BO_VE',null,1,false,'Khách rời quán trước khi thanh toán','CHO_DUYET',null)
    ) f(case_key,kind,dish,bill_key,quantity,original,by_cashier,reason,state,decision)
    join mockup_orders o using(case_key)
    left join chi_tiet_order l on l.ma_order=o.id and l.ma_mon=f.dish and (f.case_key<>'CAC_TRANG_THAI_MON' or f.dish<>'MN05' or l.trang_thai='DA_HUY')
    left join mockup_bills b on b.case_key=f.bill_key left join hoa_don h on h.ma_hoa_don=b.id;

    insert into yeu_cau_duyet(loai,ma_order,ma_hoa_don,nguoi_yeu_cau,nguoi_duyet,ly_do,ly_do_quyet_dinh,trang_thai,thoi_gian_yeu_cau,thoi_gian_duyet)
    select 'HUY_HOA_DON',h.ma_order,h.ma_hoa_don,cashier,case when h.trang_thai='DA_HUY' then manager end,
      'Đề nghị sửa thông tin người mua',case when h.trang_thai='DA_HUY' then 'Đã kiểm tra chứng từ và duyệt hủy' end,
      case when h.trang_thai='DA_HUY' then 'DA_DUYET' else 'CHO_DUYET' end,h.thoi_gian_tt+interval '5 minutes',
      case when h.trang_thai='DA_HUY' then h.thoi_gian_tt+interval '8 minutes' end
    from mockup_bills b join hoa_don h on h.ma_hoa_don=b.id
    where b.case_key in ('DOI_HUY_HOA_DON','DA_HUY_CAN_THAY_THE','DA_HUY_DA_THAY_THE');

    for row_data in select * from (values ('DONG_RONG_DA_DUYET','DONG_KHONG_THU_TIEN','B01','Order đã đóng khi chưa gọi món'),
                       ('BO_VE_DA_DUYET','BO_VE','B09','Đã đóng do khách bỏ về, lưu khoản thất thu'))
        f(case_key,order_state,table_id,reason)
    loop
        insert into orders(ma_ban,so_khach,thoi_gian_mo,thoi_gian_dong,trang_thai,nguoi_mo)
        values(row_data.table_id,2,stamp-interval '150 minutes',stamp-interval '110 minutes',row_data.order_state,waiter)
        returning ma_order into order_id;
        insert into mockup_orders values(row_data.case_key,order_id);
        if row_data.order_state='BO_VE' then
            insert into chi_tiet_order(ma_order,ma_mon,so_luong,don_gia,ghi_chu,trang_thai,nguoi_goi,thoi_gian_goi,nguoi_giao,thoi_gian_giao)
            select order_id,ma_mon,2,don_gia,'Dòng mẫu của order khách bỏ về','DA_PHUC_VU',waiter,stamp-interval '140 minutes',waiter,stamp-interval '130 minutes'
            from mon_an where ma_mon='MN01' returning so_luong*don_gia into subtotal;
            fee:=round(subtotal*0.05); vat_amount:=round((subtotal+fee)*0.08);
            update orders set tien_that_thu=subtotal+fee+vat_amount where ma_order=order_id;
        else
            subtotal:=null; fee:=null; vat_amount:=null;
        end if;
        insert into yeu_cau_duyet(loai,ma_order,tien_giam_de_xuat,so_luong_ban_dau,nguoi_yeu_cau,nguoi_duyet,ly_do,ly_do_quyet_dinh,
                                  trang_thai,thoi_gian_yeu_cau,thoi_gian_duyet)
        values(row_data.order_state,order_id,subtotal+fee+vat_amount,case when row_data.order_state='BO_VE' then 1 else 0 end,
           waiter,manager,row_data.reason,'Đã xác nhận đúng nhánh nghiệp vụ','DA_DUYET',stamp-interval '115 minutes',stamp-interval '110 minutes');
    end loop;

    insert into nhat_ky_kiem_toan(nguoi_thuc_hien,thoi_diem,thao_tac,loai_doi_tuong,ma_doi_tuong,ma_yeu_cau,ly_do)
    select q.nguoi_duyet,q.thoi_gian_duyet,q.trang_thai,'YEU_CAU_DUYET',q.ma_yeu_cau::text,q.ma_yeu_cau,q.ly_do_quyet_dinh
    from yeu_cau_duyet q where q.thoi_gian_duyet is not null
      and (q.ma_order in (select id from mockup_orders) or q.ma_hoa_don in (select id from mockup_bills));

    -- FR20: a closed shift and a cashier handoff, both recomputed from the seeded history.
    for row_data in select * from (values ('DA_CHOT',stamp-interval '3 days',stamp-interval '22 hours'),
                                          ('CHO_CHOT',stamp-interval '100 minutes',stamp+interval '30 minutes')) f(state,start_at,end_at)
    loop
        period_start := date_trunc('minute',row_data.start_at);
        period_end := date_trunc('minute',row_data.end_at);
        confirmed_at := case when row_data.state='DA_CHOT' then period_end end;
        select coalesce(sum(tien_mat),0) as cash,coalesce(sum(chuyen_khoan),0) as transfer,
               coalesce(sum(giam_gia),0) as reduced,count(*) as quantity into bill_row
        from hoa_don where thu_ngan=cashier and trang_thai='DA_THANH_TOAN' and thoi_gian_tt>=period_start and thoi_gian_tt<period_end;
        insert into bien_ban_chot_ca(bat_dau_ca,ket_thuc_ca,thu_ngan,quan_ly,thoi_diem_chot,quy_dau_ca,tien_mat_he_thong,tong_chuyen_khoan,
          tong_giam_gia,so_hoa_don_da_thu,tien_mat_thuc_dem,chenh_lech,ghi_chu,trang_thai)
        values(period_start,period_end,cashier,case when confirmed_at is not null then manager end,confirmed_at,500000,bill_row.cash,
          bill_row.transfer,bill_row.reduced,bill_row.quantity,500000+bill_row.cash+case when confirmed_at is null then -2000 else 0 end,
          case when confirmed_at is null then -2000 else 0 end,
          case when confirmed_at is null then 'Demo: thiếu 2.000 đồng so với sổ, chuyển quản lý xác nhận' else 'Demo: két khớp, biên bản đã khóa' end,row_data.state)
        returning ma_bien_ban into record_id;
        insert into hoa_don_huy_trong_ca select record_id,ma_hoa_don from hoa_don
        where thu_ngan=cashier and trang_thai='DA_HUY' and thoi_gian_tt>=period_start and thoi_gian_tt<period_end;
        insert into nhat_ky_kiem_toan(nguoi_thuc_hien,thoi_diem,thao_tac,loai_doi_tuong,ma_doi_tuong,ly_do)
          values(manager,stamp,'MOCKUP_CASE_V1','BIEN_BAN',record_id::text,row_data.state);
    end loop;

    insert into nhat_ky_kiem_toan(nguoi_thuc_hien,thoi_diem,thao_tac,loai_doi_tuong,ma_doi_tuong,ly_do)
    select manager,stamp,'MOCKUP_CASE_V1','HOA_DON',id::text,case_key from mockup_bills;
    insert into nhat_ky_kiem_toan(nguoi_thuc_hien,thoi_diem,thao_tac,loai_doi_tuong,ma_doi_tuong,ly_do)
    values(manager,stamp,'MOCKUP_DATA_V1','DEMO','V1','Đã nạp bộ dữ liệu đối chiếu mockup');
end
$fixture$;

select loai_doi_tuong as doi_tuong,ma_doi_tuong as ma,ly_do as tinh_huong
from nhat_ky_kiem_toan where thao_tac='MOCKUP_CASE_V1' order by loai_doi_tuong,ly_do;
commit;
