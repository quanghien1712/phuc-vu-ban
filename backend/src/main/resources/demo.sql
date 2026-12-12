insert into khu_vuc (ma_khu_vuc, ten_khu_vuc, mo_ta) values
    ('A', 'Sảnh chính', 'Khu A · Tầng 1'), ('B', 'Sân vườn', 'Khu B · Ngoài trời'),
    ('C', 'Tầng 2', 'Khu C · Phòng điều hòa'), ('D', 'Phòng VIP', 'Khu D · Phòng riêng');

insert into ban (ma_ban, ma_khu_vuc, so_cho, vi_tri_x, vi_tri_y) values
    ('B01','A',4,0,0), ('B02','A',4,1,0), ('B03','A',4,2,0), ('B04','A',4,3,0),
    ('B05','A',4,0,1), ('B06','A',4,1,1), ('B07','A',2,2,1), ('B08','A',2,3,1),
    ('B09','A',6,0,2), ('B10','A',6,1,2), ('B11','A',6,2,2), ('B12','A',6,3,2),
    ('B13','B',4,0,0), ('B14','B',6,1,0), ('B15','B',4,2,0), ('B16','B',6,3,0),
    ('B17','B',4,0,1), ('B18','B',6,1,1), ('B19','B',4,2,1), ('B20','B',6,3,1),
    ('B21','C',6,0,0), ('B22','C',8,1,0), ('B23','C',6,2,0),
    ('B24','C',8,0,1), ('B25','C',6,1,1), ('B26','C',8,2,1),
    ('VIP01','D',10,0,0), ('VIP02','D',10,1,0), ('VIP03','D',12,0,1), ('VIP04','D',12,1,1);

insert into danh_muc (ma_danh_muc, ten_danh_muc, thu_tu_hien_thi) values
    ('DM01','Khai vị và salad',1), ('DM02','Món chính',2), ('DM03','Lẩu và đồ nhúng',3),
    ('DM04','Rau và món ăn kèm',4), ('DM05','Đồ uống và bia',5), ('DM06','Tráng miệng',6);

insert into mon_an (ma_mon, ma_danh_muc, ten_mon, don_vi_tinh, don_gia) values
    ('MN01','DM01','Nộm ngó sen tôm thịt','Đĩa',85000), ('MN02','DM01','Salad ức gà sốt mè rang','Đĩa',75000),
    ('MN03','DM01','Khoai tây chiên bơ tỏi','Đĩa',55000), ('MN04','DM01','Nem tươi cuốn tôm thịt','Phần',80000),
    ('MN05','DM02','Bò lúc lắc khoai tây','Đĩa',165000), ('MN06','DM02','Gà ta hấp lá chanh (nửa con)','Đĩa',185000),
    ('MN07','DM02','Cá lăng nướng riềng mẻ','Phần',245000), ('MN08','DM02','Tôm sú hấp nước dừa tươi','Đĩa',220000),
    ('MN09','DM03','Lẩu riêu cua bắp bò sườn sụn','Nồi',320000), ('MN10','DM03','Lẩu thái hải sản chua cay','Nồi',340000),
    ('MN11','DM03','Ba chỉ bò Mỹ nhúng thêm','Đĩa',95000), ('MN12','DM04','Rau tổng hợp và váng đậu','Phần',45000),
    ('MN13','DM05','Bia Trúc Bạch / bia hơi','Lon/Cốc',28000), ('MN14','DM05','Trà đào cam sả tươi','Ly',45000),
    ('MN15','DM05','Nước suối / nước ngọt','Chai/Lon',20000), ('MN16','DM06','Chè khúc bạch / hoa quả','Bát/Đĩa',38000);

update mon_an set het_mon = true where ma_mon = 'MN07';
update ban set trang_thai = 'CHO_THANH_TOAN' where ma_ban = 'B02';
update ban set trang_thai = 'CO_KHACH' where ma_ban = 'B05';
update ban set trang_thai = 'DANG_DON' where ma_ban = 'B09';

insert into orders (ma_ban, so_khach, thoi_gian_mo, trang_thai, nguoi_mo)
select 'B02', 2, now() - interval '45 minutes', 'DANG_MO', ma_nhan_vien from nhan_vien where ten_dang_nhap = 'phucvu'
union all
select 'B05', 4, now() - interval '12 minutes', 'DANG_MO', ma_nhan_vien from nhan_vien where ten_dang_nhap = 'phucvu';

insert into chi_tiet_order (ma_order, ma_mon, so_luong, don_gia, trang_thai, nguoi_goi, thoi_gian_goi,
                           nguoi_giao, thoi_gian_giao)
select o.ma_order, m.ma_mon, 2, m.don_gia, 'DA_PHUC_VU', o.nguoi_mo, now() - interval '42 minutes',
       o.nguoi_mo, now() - interval '32 minutes'
from orders o cross join mon_an m where o.ma_ban = 'B02' and m.ma_mon in ('MN04', 'MN14');

insert into chi_tiet_order (ma_order, ma_mon, so_luong, don_gia, ghi_chu, trang_thai, nguoi_goi, thoi_gian_goi,
                           nguoi_bat_dau, thoi_gian_bat_dau, nguoi_hoan_tat, thoi_gian_hoan_tat)
select o.ma_order, m.ma_mon, f.quantity, m.don_gia, f.note, f.state, o.nguoi_mo, now() - interval '8 minutes',
       case when f.state <> 'CHO' then e.ma_nhan_vien end,
       case when f.state <> 'CHO' then now() - interval '5 minutes' end,
       case when f.state = 'XONG' then e.ma_nhan_vien end,
       case when f.state = 'XONG' then now() - interval '2 minutes' end
from (values ('MN05', 1, 'Không hành tây', 'CHO'), ('MN09', 1, 'Nước lẩu nhạt vừa', 'DANG_LAM'),
             ('MN14', 2, 'Một ly ít đá', 'XONG')) f(dish, quantity, note, state)
join mon_an m on m.ma_mon = f.dish cross join orders o cross join nhan_vien e
where o.ma_ban = 'B05' and e.ten_dang_nhap = 'bep';
