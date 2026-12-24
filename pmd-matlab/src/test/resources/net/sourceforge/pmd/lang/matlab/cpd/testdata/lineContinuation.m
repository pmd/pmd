x = 2 ... #Some comment
  + 2;
lines = allLineNrs(allLineNrs > allScopes(iScope).FirstLine ...
    & allLineNrs > lineNrsSorted(iScope) ... #126, comment
    & allLineNrs < allScopes(iScope).LastLine);
names = {first'... don't forget the second one
    'second', .... four dots
    'third ...', "fourth ..."};
numbers = [1, 2.5... #1
    3... isn't a float
    4...
    1e3...
    .5];
% CPD-OFF
5... #ignored
    + 6;
% CPD-ON
done = true;
