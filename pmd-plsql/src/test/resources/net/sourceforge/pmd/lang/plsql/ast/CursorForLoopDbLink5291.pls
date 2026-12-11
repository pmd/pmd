--
-- BSD-style license; for more info see http://pmd.sourceforge.net/license.html
--

DECLARE
    v_result_column1 VARCHAR2(50);
    v_result_column2 NUMBER;
BEGIN
    FOR rec IN (SELECT column1, column2
                FROM remote_table@DBLINK_TEST)
    LOOP
        v_result_column1 := rec.column1;
        v_result_column2 := rec.column2;
    END LOOP;

    FOR rec IN (SELECT r.column1
                FROM scott.remote_table@DBLINK_TEST r
                WHERE r.column2 > 0)
    LOOP
        v_result_column1 := rec.column1;
    END LOOP;
END;
/
