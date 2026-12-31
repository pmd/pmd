--
-- See https://github.com/pmd/pmd/issues/6248
--

create or replace package body test_pkg as

  procedure test_proc(p_param1 in number, p_param2 in number) is
    test_rec test%rowtype;
  begin
    test_rec.column1 := p_param2;
    testpackage.testcolumn := test_rec.column2;
    testpackage.rec.column1 := p_param2;
    test_rec.address.city := 'Zurich';
    tab(p_param1).column1 := p_param2;
    test_rec.tab(p_param1) := p_param2;
    testpackage.tab(p_param1).column1 := p_param2;
    matrix(p_param1)(p_param2) := 0;
  end test_proc;

end test_pkg;
/
