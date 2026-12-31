# サーバーのページの値を替える（セッション resync・board。値だけが届き、打った文字とスクロールは残る）
ef state set resync status サーバーの文: 書き換えた
ef state set resync hot true
ef state set board status サーバーの文: 書き換えた
ef state set board hot true
