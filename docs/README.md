# PMD Documentation

The snapshot documentation (build by github pages) is available at: <https://pmd.github.io/pmd/>.

The same documentation (build with our own scripts) is available at: <https://docs.pmd-code.org/snapshot/>. 

The documentation for the latest release is at: <https://docs.pmd-code.org/latest/>

## Site Theme

This site was built using the tomjohnson1492/documentation-theme-jekyll theme

A Jekyll-based theme designed for documentation and help systems. See the link for detailed instructions on setting up and configuring everything. http://idratherbewriting.com/documentation-theme-jekyll/

## Building using Script

```shell
bash build-docs.sh
```

This will run bundler to fetch and potentially update the ruby gems.
And then it will execute jekyll, build an offline site and run an internal link check.
Open the file `_site/index.html` with your browser to see the site.

To skip the internal link check, run

```shell
bash build-docs.sh --skip-check
```

To check external links as well, run

```shell
bash build-docs.sh --external-check
```

## Building using Bundler

    bundle install # once
    bundle exec jekyll serve

Go to: http://localhost:4005/

This variant is useful to get constant updates: When you modify a file, jekyll will automatically rebuild
the site, so you just need to hit Refresh in the browser to see the update.

## Building using Docker

    docker build --no-cache -t pmd-doc . # once
    docker run --rm=true -v "$PWD:/src" -p 4005:4005 pmd-doc serve -H 0.0.0.0

Go to: http://localhost:4005/
